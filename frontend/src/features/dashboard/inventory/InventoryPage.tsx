import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useOutletContext, useSearchParams } from 'react-router-dom';
import { Edit2, Layers, Package, Plus, RefreshCw, SlidersHorizontal, Trash2 } from 'lucide-react';
import {
  catalogApi,
  inventoryApi,
  type CategoryDto,
  type InventoryMovementDto,
  type InventoryRowDto,
  type ProductDto,
} from '@/domains/catalog';
import type { DomainRole } from '@/domains/auth';
import type { Shop } from '@/domains/tenant';
import { FilterToolbar, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  ConfirmDialog,
  DataTable,
  Switch,
  Tabs,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';
import { AdjustRentalStockModal } from './AdjustRentalStockModal';
import { AdjustSaleStockModal } from './AdjustSaleStockModal';
import { ProductFormDrawer } from './ProductFormDrawer';
import { RentalUnitsDrawer } from './RentalUnitsDrawer';

const CATALOG_FILTERS = [
  { id: 'ALL', label: 'Tất cả' },
  { id: 'RENTAL', label: 'Cho thuê' },
  { id: 'SALE', label: 'Có bán' },
  { id: 'PUBLISHED', label: 'Đang hiển thị' },
  { id: 'DRAFT', label: 'Bản nháp' },
];

export const InventoryPage: React.FC = () => {
  const { shop, currentRole } = useOutletContext<{ shop: Shop; currentRole?: DomainRole }>();
  const canManageInventory = currentRole !== 'SHOP_STAFF';
  const [searchParams] = useSearchParams();
  const { toast } = useToast();

  const [activeTab, setActiveTab] = useState<'catalog' | 'rental' | 'sale'>('catalog');
  const [categories, setCategories] = useState<CategoryDto[]>([]);
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [inventoryRows, setInventoryRows] = useState<InventoryRowDto[]>([]);
  const [movements, setMovements] = useState<InventoryMovementDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const [search, setSearch] = useState(() => searchParams.get('search') || '');
  const [catalogChip, setCatalogChip] = useState('ALL');

  const [editingProduct, setEditingProduct] = useState<ProductDto | null>(null);
  const [isProductFormOpen, setIsProductFormOpen] = useState(false);
  const [adjustRentalRow, setAdjustRentalRow] = useState<InventoryRowDto | null>(null);
  const [unitsDrawerRow, setUnitsDrawerRow] = useState<InventoryRowDto | null>(null);
  const [adjustSaleRow, setAdjustSaleRow] = useState<InventoryRowDto | null>(null);
  const [archiveTarget, setArchiveTarget] = useState<ProductDto | null>(null);
  const [isArchiving, setIsArchiving] = useState(false);

  const loadAll = useCallback(async () => {
    setIsLoading(true);
    try {
      const [cats, prods, inv, mvs] = await Promise.all([
        catalogApi.listCategories(shop.id),
        catalogApi.listProducts(shop.id),
        inventoryApi.getInventorySnapshot(shop.id),
        inventoryApi.listMovements(shop.id),
      ]);
      setCategories(cats);
      setProducts(prods);
      setInventoryRows(inv);
      setMovements(mvs);
    } catch (err) {
      toast.error('Không thể tải dữ liệu sản phẩm & tồn kho', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [shop.id, toast]);

  useEffect(() => {
    loadAll();
  }, [loadAll]);

  const handleArchiveProduct = async () => {
    if (!archiveTarget) return;
    setIsArchiving(true);
    try {
      await catalogApi.archiveProduct(shop.id, archiveTarget.id);
      toast.success(`Đã lưu trữ sản phẩm "${archiveTarget.title}"`);
      setArchiveTarget(null);
      await loadAll();
    } catch (err) {
      toast.error('Không thể lưu trữ sản phẩm', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsArchiving(false);
    }
  };

  const categoryMap = useMemo(
    () => new Map(categories.map((c) => [c.id, c.name])),
    [categories]
  );

  const stockSummaryByProduct = useMemo(() => {
    const map = new Map<string, { usableRental: number; availableSale: number }>();
    for (const row of inventoryRows) {
      const curr = map.get(row.productId) || { usableRental: 0, availableSale: 0 };
      curr.usableRental += row.rentalStock.usableQuantity;
      curr.availableSale += row.saleStock.availableQuantity;
      map.set(row.productId, curr);
    }
    return map;
  }, [inventoryRows]);

  const filteredProducts = useMemo(() => {
    const q = search.trim().toLowerCase();
    return products.filter((p) => {
      if (catalogChip === 'RENTAL' && !p.supportsRental) return false;
      if (catalogChip === 'SALE' && !p.supportsSale) return false;
      if (catalogChip === 'PUBLISHED' && !p.isPublished) return false;
      if (catalogChip === 'DRAFT' && p.isPublished) return false;
      if (!q) return true;
      return (
        p.title.toLowerCase().includes(q) ||
        p.sku.toLowerCase().includes(q) ||
        p.variants.some((v) => v.variantSku.toLowerCase().includes(q))
      );
    });
  }, [catalogChip, products, search]);

  const rentalRows = useMemo(
    () => inventoryRows.filter((r) => r.supportsRental),
    [inventoryRows]
  );
  const saleRows = useMemo(
    () => inventoryRows.filter((r) => r.supportsSale),
    [inventoryRows]
  );

  const handleTogglePublish = async (p: ProductDto) => {
    try {
      await catalogApi.updateProduct(shop.id, p.id, {
        categoryId: p.categoryId,
        title: p.title,
        description: p.description,
        supportsRental: p.supportsRental,
        supportsSale: p.supportsSale,
        isPublished: !p.isPublished,
        includedAccessories: p.includedAccessories,
        images: p.images,
      });
      setProducts((prev) =>
        prev.map((item) =>
          item.id === p.id ? { ...item, isPublished: !item.isPublished } : item
        )
      );
      toast.success(p.isPublished ? 'Đã chuyển sản phẩm về bản nháp' : 'Đã bật hiển thị lên Storefront');
    } catch (err) {
      toast.error('Không thể đổi trạng thái hiển thị', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const catalogColumns: DataTableColumn<ProductDto>[] = [
    {
      id: 'product',
      header: 'Sản phẩm',
      isMobilePrimary: true,
      cell: (p) => (
        <div className="flex items-center gap-3 min-w-0">
          <div className="w-10 aspect-[3/4] rounded-md bg-surface-subtle border border-border-default overflow-hidden shrink-0 flex items-center justify-center">
            {p.images[0] ? (
              <img src={p.images[0]} alt="" className="w-full h-full object-cover" />
            ) : (
              <Package className="w-4 h-4 text-ink-subtle" />
            )}
          </div>
          <div className="min-w-0">
            <p className="text-xs font-semibold text-ink truncate">{p.title}</p>
            <p className="text-[11px] font-mono text-ink-muted">
              {p.sku} · {p.variants.length} biến thể
            </p>
          </div>
        </div>
      ),
    },
    {
      id: 'category',
      header: 'Danh mục',
      cell: (p) => (
        <span className="text-xs text-ink-muted">
          {(p.categoryId && categoryMap.get(p.categoryId)) || 'Chưa phân loại'}
        </span>
      ),
    },
    {
      id: 'pricing',
      header: 'Bảng giá trực tiếp',
      cell: (p) => {
        const first = p.variants[0];
        return (
          <div className="text-xs font-mono tabular-nums space-y-0.5">
            {p.supportsRental && (
              <p className="text-ink">
                Thuê: <strong>{formatVnd(first?.rentalBasePrice || 0)}</strong>
              </p>
            )}
            {p.supportsSale && (
              <p className="text-ink-muted">Bán: {formatVnd(first?.salePrice || 0)}</p>
            )}
          </div>
        );
      },
    },
    {
      id: 'stock',
      header: 'Tổng tồn khả dụng',
      cell: (p) => {
        const sum = stockSummaryByProduct.get(p.id) || { usableRental: 0, availableSale: 0 };
        return (
          <div className="flex flex-wrap gap-1.5">
            {p.supportsRental && (
              <Badge tone={sum.usableRental > 0 ? 'success' : 'warning'} size="sm">
                Thuê: {sum.usableRental}
              </Badge>
            )}
            {p.supportsSale && (
              <Badge tone={sum.availableSale > 0 ? 'info' : 'neutral'} size="sm">
                Bán: {sum.availableSale}
              </Badge>
            )}
          </div>
        );
      },
    },
    {
      id: 'publish',
      header: 'Hiển thị',
      cell: (p) => (
        <div onClick={(e) => e.stopPropagation()}>
          <Switch
            checked={p.isPublished}
            disabled={!canManageInventory}
            onChange={() => handleTogglePublish(p)}
            label={p.isPublished ? 'Đang mở' : 'Nháp'}
          />
        </div>
      ),
    },
    ...(canManageInventory
      ? [
          {
            id: 'actions',
            header: '',
            align: 'right' as const,
            cell: (p: ProductDto) => (
              <div className="flex items-center justify-end gap-1">
                <Button
                  variant="ghost"
                  size="sm"
                  leftIcon={<Edit2 className="w-3.5 h-3.5" />}
                  onClick={(e) => {
                    e.stopPropagation();
                    setEditingProduct(p);
                    setIsProductFormOpen(true);
                  }}
                >
                  Sửa
                </Button>
                <Button
                  variant="ghost"
                  size="iconSm"
                  aria-label={`Lưu trữ sản phẩm ${p.title}`}
                  title="Lưu trữ / Xóa sản phẩm"
                  onClick={(e) => {
                    e.stopPropagation();
                    setArchiveTarget(p);
                  }}
                >
                  <Trash2 className="w-3.5 h-3.5 text-status-danger" />
                </Button>
              </div>
            ),
          },
        ]
      : []),
  ];

  const rentalColumns: DataTableColumn<InventoryRowDto>[] = [
    {
      id: 'variant',
      header: 'Sản phẩm · Biến thể',
      isMobilePrimary: true,
      cell: (r) => (
        <div>
          <p className="text-xs font-semibold text-ink">{r.productTitle}</p>
          <p className="text-[11px] text-ink-muted">
            Size {r.sizeLabel || 'Free'} · {r.colorLabel || 'Mặc định'} ·{' '}
            <span className="font-mono">{r.variantSku}</span>
          </p>
        </div>
      ),
    },
    {
      id: 'total',
      header: 'Tổng số chiếc',
      align: 'right',
      cell: (r) => <span className="font-mono text-xs">{r.rentalStock.quantityTotal}</span>,
    },
    {
      id: 'maint',
      header: 'Đang bảo trì / hỏng',
      align: 'right',
      cell: (r) => (
        <span className="font-mono text-xs text-status-warning-text">
          {r.rentalStock.quantityMaintenance}
        </span>
      ),
    },
    {
      id: 'usable',
      header: 'Khả dụng cho thuê',
      align: 'right',
      cell: (r) => (
        <Badge tone={r.rentalStock.usableQuantity > 0 ? 'success' : 'danger'} size="sm">
          {r.rentalStock.usableQuantity} chiếc
        </Badge>
      ),
    },
    {
      id: 'act',
      header: '',
      align: 'right' as const,
      cell: (r: InventoryRowDto) => (
        <div className="inline-flex flex-wrap items-center justify-end gap-1.5">
          <Button
            variant="secondary"
            size="sm"
            leftIcon={<Layers className="w-3.5 h-3.5" />}
            onClick={() => setUnitsDrawerRow(r)}
          >
            Từng chiếc ({r.rentalStock.quantityTotal})
          </Button>
          {canManageInventory && (
            <Button
              variant="outline"
              size="sm"
              leftIcon={<SlidersHorizontal className="w-3.5 h-3.5" />}
              onClick={() => setAdjustRentalRow(r)}
            >
              Điều chỉnh tồn
            </Button>
          )}
        </div>
      ),
    },
  ];

  const saleColumns: DataTableColumn<InventoryRowDto>[] = [
    {
      id: 'variant',
      header: 'Sản phẩm · Biến thể',
      isMobilePrimary: true,
      cell: (r) => (
        <div>
          <p className="text-xs font-semibold text-ink">{r.productTitle}</p>
          <p className="text-[11px] text-ink-muted">
            Size {r.sizeLabel || 'Free'} · {r.colorLabel || 'Mặc định'} ·{' '}
            <span className="font-mono">{r.variantSku}</span>
          </p>
        </div>
      ),
    },
    {
      id: 'onhand',
      header: 'Tồn thực tế',
      align: 'right',
      cell: (r) => <span className="font-mono text-xs">{r.saleStock.quantityOnHand}</span>,
    },
    {
      id: 'reserved',
      header: 'Đang giữ đơn',
      align: 'right',
      cell: (r) => (
        <span className="font-mono text-xs text-status-warning-text">
          {r.saleStock.quantityReserved}
        </span>
      ),
    },
    {
      id: 'avail',
      header: 'Còn bán được',
      align: 'right',
      cell: (r) => (
        <Badge tone={r.saleStock.availableQuantity > 0 ? 'info' : 'neutral'} size="sm">
          {r.saleStock.availableQuantity} chiếc
        </Badge>
      ),
    },
    ...(canManageInventory
      ? [
          {
            id: 'act',
            header: '',
            align: 'right' as const,
            cell: (r: InventoryRowDto) => (
              <Button
                variant="outline"
                size="sm"
                leftIcon={<SlidersHorizontal className="w-3.5 h-3.5" />}
                onClick={() => setAdjustSaleRow(r)}
              >
                Nhập / Kiểm kê
              </Button>
            ),
          },
        ]
      : []),
  ];

  const movementColumns: DataTableColumn<InventoryMovementDto>[] = [
    {
      id: 'time',
      header: 'Thời gian',
      isMobilePrimary: true,
      cell: (m) => (
        <span className="font-mono text-xs text-ink-muted">{formatDateTimeVi(m.recordedAt)}</span>
      ),
    },
    {
      id: 'type',
      header: 'Kho / Loại',
      cell: (m) => {
        const isRental = m.movementType.toUpperCase().includes('RENTAL');
        return (
          <div className="flex items-center gap-1.5">
            <Badge tone={isRental ? 'primary' : 'info'} size="sm">
              {isRental ? 'RENTAL' : 'SALE'}
            </Badge>
            <span className="text-xs text-ink-muted">{m.movementType}</span>
          </div>
        );
      },
    },
    {
      id: 'delta',
      header: 'Biến động',
      align: 'right',
      cell: (m) => (
        <span
          className={`font-mono text-xs font-semibold ${
            m.quantityDelta >= 0 ? 'text-status-success-text' : 'text-status-danger-text'
          }`}
        >
          {m.quantityDelta >= 0 ? `+${m.quantityDelta}` : m.quantityDelta}
        </span>
      ),
    },
    {
      id: 'reason',
      header: 'Lý do',
      cell: (m) => <span className="text-xs text-ink">{m.reason || '—'}</span>,
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Sản phẩm, Bảng giá & Tồn kho"
        subtitle="Định giá thuê/bán trực tiếp trên từng biến thể và quản lý tồn kho theo số lượng (Không QR)."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={loadAll}
              disabled={isLoading}
            >
              Làm mới
            </Button>
            {canManageInventory && (
              <Button
                variant="primary"
                size="sm"
                leftIcon={<Plus className="w-4 h-4" />}
                onClick={() => {
                  setEditingProduct(null);
                  setIsProductFormOpen(true);
                }}
              >
                Thêm sản phẩm
              </Button>
            )}
          </div>
        }
      />

      <Tabs
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as 'catalog' | 'rental' | 'sale')}
        items={[
          { id: 'catalog', label: 'Sản phẩm & Bảng giá', count: products.length },
          { id: 'rental', label: 'Tồn kho Cho thuê', count: rentalRows.length },
          { id: 'sale', label: 'Tồn kho Bán', count: saleRows.length },
        ]}
      />

      {activeTab === 'catalog' && (
        <div className="space-y-4">
          <FilterToolbar
            searchValue={search}
            onSearchChange={setSearch}
            searchPlaceholder="Tìm theo tên sản phẩm, mã SKU..."
            filters={CATALOG_FILTERS}
            activeFilterId={catalogChip}
            onFilterChange={setCatalogChip}
          />
          <DataTable
            columns={catalogColumns}
            data={filteredProducts}
            getRowKey={(p) => p.id}
            isLoading={isLoading}
            onRowClick={
              canManageInventory
                ? (p) => {
                    setEditingProduct(p);
                    setIsProductFormOpen(true);
                  }
                : undefined
            }
            emptyTitle="Chưa có sản phẩm nào"
            emptyDescription="Bấm 'Thêm sản phẩm' để tạo mẫu áo dài/đầm và cấu hình bảng giá trực tiếp."
          />
        </div>
      )}

      {activeTab === 'rental' && (
        <div className="space-y-6">
          <DataTable
            columns={rentalColumns}
            data={rentalRows}
            getRowKey={(r) => r.variantId}
            isLoading={isLoading}
            emptyTitle="Chưa có biến thể cho thuê"
            emptyDescription="Tạo sản phẩm có bật 'Hỗ trợ Cho thuê' để nhập số lượng tồn kho."
          />

          <div className="space-y-2.5">
            <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Lịch sử biến động kho gần đây ({movements.length})
            </h2>
            <DataTable
              columns={movementColumns}
              data={movements.slice(0, 15)}
              getRowKey={(m) => m.id}
              isLoading={isLoading}
              emptyTitle="Chưa có biến động kho nào"
            />
          </div>
        </div>
      )}

      {activeTab === 'sale' && (
        <div className="space-y-6">
          <DataTable
            columns={saleColumns}
            data={saleRows}
            getRowKey={(r) => r.variantId}
            isLoading={isLoading}
            emptyTitle="Chưa có biến thể bán sở hữu"
            emptyDescription="Bật 'Hỗ trợ Bán sở hữu' trên sản phẩm để quản lý tồn kho bán."
          />

          <div className="space-y-2.5">
            <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Lịch sử biến động kho gần đây ({movements.length})
            </h2>
            <DataTable
              columns={movementColumns}
              data={movements.slice(0, 15)}
              getRowKey={(m) => m.id}
              isLoading={isLoading}
              emptyTitle="Chưa có biến động kho nào"
            />
          </div>
        </div>
      )}

      <ProductFormDrawer
        shopId={shop.id}
        product={editingProduct}
        categories={categories}
        isOpen={isProductFormOpen}
        onClose={() => setIsProductFormOpen(false)}
        onSaved={loadAll}
        onCategoryCreated={(cat) => setCategories((prev) => [...prev, cat])}
      />

      <AdjustRentalStockModal
        shopId={shop.id}
        row={adjustRentalRow}
        isOpen={Boolean(adjustRentalRow)}
        onClose={() => setAdjustRentalRow(null)}
        onAdjusted={loadAll}
      />

      <RentalUnitsDrawer
        shopId={shop.id}
        row={unitsDrawerRow}
        canManage={canManageInventory}
        isOpen={Boolean(unitsDrawerRow)}
        onClose={() => setUnitsDrawerRow(null)}
        onChanged={loadAll}
      />

      <AdjustSaleStockModal
        shopId={shop.id}
        row={adjustSaleRow}
        isOpen={Boolean(adjustSaleRow)}
        onClose={() => setAdjustSaleRow(null)}
        onAdjusted={loadAll}
      />

      <ConfirmDialog
        isOpen={Boolean(archiveTarget)}
        onClose={() => setArchiveTarget(null)}
        onConfirm={handleArchiveProduct}
        isLoading={isArchiving}
        variant="danger"
        title={`Lưu trữ sản phẩm "${archiveTarget?.title || ''}"?`}
        description="Sản phẩm sẽ bị ẩn khỏi cửa hàng và không tính vào giới hạn gói. Nếu còn đơn thuê/mua đang mở, hệ thống sẽ từ chối lưu trữ."
        confirmLabel="Xác nhận lưu trữ"
      />
    </div>
  );
};
