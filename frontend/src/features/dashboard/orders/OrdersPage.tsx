import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { useOutletContext, useSearchParams } from 'react-router-dom';
import { Plus, RefreshCw } from 'lucide-react';
import {
  bookingApi,
  HOLD_STAGE_META,
  RENTAL_STATUS_META,
  type RentalOrderDto,
} from '@/domains/rental';
import type { DomainRole } from '@/domains/auth';
import type { Shop } from '@/domains/tenant';
import { FilterToolbar, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  DataTable,
  SegmentedControl,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';
import { RentalOrderDetailDrawer } from './RentalOrderDetailDrawer';
import { SaleOrdersTab } from './SaleOrdersTab';
import { WalkInPosDrawer } from './WalkInPosDrawer';

const STATUS_CHIPS = [
  { id: 'ALL', label: 'Tất cả' },
  { id: 'PENDING_PAYMENT', label: 'Chờ cọc 30%' },
  { id: 'CONFIRMED', label: 'Đã xác nhận' },
  { id: 'IN_PROGRESS', label: 'Đang thuê' },
  { id: 'SETTLEMENT_PENDING', label: 'Còn công nợ' },
  { id: 'COMPLETED', label: 'Hoàn tất' },
  { id: 'CANCELLED', label: 'Đã hủy' },
  { id: 'EXPIRED', label: 'Hết hạn' },
];

export const OrdersPage: React.FC = () => {
  const { shop, currentRole } = useOutletContext<{ shop: Shop; currentRole?: DomainRole }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const { toast } = useToast();

  const [mode, setMode] = useState<'RENTAL' | 'SALE'>(() =>
    searchParams.get('tab') === 'sales' ? 'SALE' : 'RENTAL'
  );
  const [saleRefreshKey, setSaleRefreshKey] = useState(0);
  const [orders, setOrders] = useState<RentalOrderDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState<string>(
    () => searchParams.get('status') || 'ALL'
  );
  const [selectedOrder, setSelectedOrder] = useState<RentalOrderDto | null>(null);
  const [isWalkInOpen, setIsWalkInOpen] = useState(
    () => searchParams.get('action') === 'walkin'
  );
  const [isPosSaleOpen, setIsPosSaleOpen] = useState(
    () => searchParams.get('action') === 'pos-sale'
  );

  const loadOrders = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await bookingApi.listOrders(shop.id);
      setOrders(data);

      const paramOrderId = searchParams.get('orderId');
      if (paramOrderId) {
        const matched = data.find((o) => o.id === paramOrderId);
        if (matched) setSelectedOrder(matched);
      }
    } catch (err) {
      toast.error('Không thể tải danh sách đơn thuê', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [searchParams, shop.id, toast]);

  useEffect(() => {
    loadOrders();
  }, [loadOrders]);

  useEffect(() => {
    const tabParam = searchParams.get('tab');
    if (tabParam === 'sales') {
      setMode('SALE');
    } else if (tabParam === 'rental') {
      setMode('RENTAL');
    }
    if (searchParams.get('action') === 'walkin') {
      setIsWalkInOpen(true);
    }
    if (searchParams.get('action') === 'pos-sale') {
      setMode('SALE');
      setIsPosSaleOpen(true);
    }
    const statusParam = searchParams.get('status');
    if (statusParam) {
      setStatusFilter(statusParam);
    }
  }, [searchParams]);

  const filteredOrders = useMemo(() => {
    const q = search.trim().toLowerCase();
    return orders.filter((o) => {
      if (statusFilter !== 'ALL' && o.status !== statusFilter) return false;
      if (!q) return true;
      return (
        o.publicCode.toLowerCase().includes(q) ||
        (o.customer?.contactName || '').toLowerCase().includes(q) ||
        (o.customer?.contactPhone || '').toLowerCase().includes(q) ||
        o.items.some((i) => i.productTitle.toLowerCase().includes(q))
      );
    });
  }, [orders, search, statusFilter]);

  const statusChipsWithCount = useMemo(
    () =>
      STATUS_CHIPS.map((chip) => ({
        ...chip,
        count:
          chip.id === 'ALL'
            ? orders.length
            : orders.filter((o) => o.status === chip.id).length,
      })),
    [orders]
  );

  const handleOrderUpdated = (updated: RentalOrderDto) => {
    setOrders((prev) => prev.map((o) => (o.id === updated.id ? updated : o)));
    setSelectedOrder(updated);
  };

  const handleWalkInCreated = (created: RentalOrderDto) => {
    setOrders((prev) => [created, ...prev]);
    setSelectedOrder(created);
    if (searchParams.get('action') === 'walkin') {
      const next = new URLSearchParams(searchParams);
      next.delete('action');
      setSearchParams(next, { replace: true });
    }
  };

  const columns: DataTableColumn<RentalOrderDto>[] = [
    {
      id: 'code',
      header: 'Mã đơn',
      isMobilePrimary: true,
      cell: (row) => (
        <div>
          <span className="font-mono text-xs font-semibold text-primary block">
            {row.publicCode}
          </span>
          <span className="text-[11px] text-ink-muted">
            {row.channel === 'IN_STORE_POS' ? 'Quầy POS' : 'Storefront'}
          </span>
        </div>
      ),
    },
    {
      id: 'customer',
      header: 'Khách hàng',
      cell: (row) => (
        <div>
          <p className="text-xs font-medium text-ink">{row.customer?.contactName || 'Khách lẻ'}</p>
          <p className="text-[11px] font-mono text-ink-muted">{row.customer?.contactPhone || '—'}</p>
        </div>
      ),
    },
    {
      id: 'items',
      header: 'Mẫu thuê',
      cell: (row) => (
        <div className="max-w-[220px]">
          <p className="text-xs text-ink truncate">
            {row.items[0]?.productTitle || 'Trang phục'}
            {row.items.length > 1 ? ` (+${row.items.length - 1})` : ''}
          </p>
          <p className="text-[11px] text-ink-muted">
            {row.items.reduce((sum, i) => sum + i.quantity, 0)} bộ
          </p>
        </div>
      ),
    },
    {
      id: 'dates',
      header: 'Lịch nhận / trả',
      cell: (row) => (
        <div className="text-[11px] font-mono tabular-nums text-ink-muted">
          <p>Nhận: {formatDateTimeVi(row.pickupAt)}</p>
          <p>Trả: {formatDateTimeVi(row.returnDueAt)}</p>
        </div>
      ),
    },
    {
      id: 'money',
      header: 'Thuê & Cọc',
      align: 'right',
      cell: (row) => (
        <div className="font-mono tabular-nums">
          <p className="text-xs font-semibold text-ink">{formatVnd(row.rentalAmount)}</p>
          <p className="text-[11px] text-ink-muted">
            Cọc: {formatVnd(row.depositCollected || row.depositRequired)}
          </p>
        </div>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => {
        const meta = RENTAL_STATUS_META[row.status] || RENTAL_STATUS_META.PENDING_PAYMENT;
        const hold = HOLD_STAGE_META[row.holdStage];
        return (
          <div className="flex flex-col items-start gap-1">
            <Badge tone={meta.tone} size="sm" withDot>
              {meta.label}
            </Badge>
            {row.status === 'PENDING_PAYMENT' && hold && (
              <span className="text-[10px] text-ink-muted">{hold.label}</span>
            )}
            {row.status === 'CONFIRMED' &&
              new Date(row.pickupAt).getTime() < new Date().getTime() && (
                <Badge tone="warning" size="sm">
                  Quá giờ nhận đồ
                </Badge>
              )}
          </div>
        );
      },
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Đơn hàng Cho thuê & Giao nhận"
        subtitle="Quản lý vòng đời đơn thuê theo số lượng, đối soát cọc 30%, giao đồ và tất toán 1 bước."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <SegmentedControl
              ariaLabel="Loại đơn hàng"
              size="sm"
              value={mode}
              onChange={(v) => setMode(v as 'RENTAL' | 'SALE')}
              options={[
                { value: 'RENTAL', label: 'Đơn Cho Thuê' },
                { value: 'SALE', label: 'Đơn Bán Hàng' },
              ]}
            />
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={() => {
                if (mode === 'SALE') {
                  setSaleRefreshKey((k) => k + 1);
                } else {
                  loadOrders();
                }
              }}
              disabled={isLoading}
            >
              Làm mới
            </Button>
            <Button
              variant="primary"
              size="sm"
              leftIcon={<Plus className="w-4 h-4" />}
              onClick={() =>
                mode === 'SALE' ? setIsPosSaleOpen(true) : setIsWalkInOpen(true)
              }
            >
              {mode === 'SALE' ? 'Bán tại quầy' : 'Tạo đơn Walk-in'}
            </Button>
          </div>
        }
      />

      {mode === 'SALE' ? (
        <SaleOrdersTab
          shopId={shop.id}
          shippingFee={shop.shippingFee ?? 0}
          freeShippingThreshold={shop.freeShippingThreshold ?? null}
          canCancelPaid={currentRole !== 'SHOP_STAFF'}
          refreshKey={saleRefreshKey}
          isPosOpen={isPosSaleOpen}
          onOpenPos={() => setIsPosSaleOpen(true)}
          onClosePos={() => setIsPosSaleOpen(false)}
        />
      ) : (
        <div className="space-y-4">
          <FilterToolbar
            searchValue={search}
            onSearchChange={setSearch}
            searchPlaceholder="Tìm mã đơn (DXR-...), tên, SĐT khách hoặc tên mẫu..."
            filters={statusChipsWithCount}
            activeFilterId={statusFilter}
            onFilterChange={setStatusFilter}
          />

          <DataTable
            columns={columns}
            data={filteredOrders}
            getRowKey={(r) => r.id}
            isLoading={isLoading}
            onRowClick={(row) => setSelectedOrder(row)}
            emptyTitle="Chưa có đơn thuê nào khớp bộ lọc"
            emptyDescription="Thử bỏ bộ lọc hoặc bấm 'Tạo đơn Walk-in' để tạo đơn thuê mới tại quầy."
          />
        </div>
      )}

      <RentalOrderDetailDrawer
        order={selectedOrder}
        shopId={shop.id}
        currentRole={currentRole}
        isOpen={Boolean(selectedOrder)}
        onClose={() => setSelectedOrder(null)}
        onOrderUpdated={handleOrderUpdated}
      />

      <WalkInPosDrawer
        shopId={shop.id}
        isOpen={isWalkInOpen}
        onClose={() => setIsWalkInOpen(false)}
        onCreated={handleWalkInCreated}
      />
    </div>
  );
};
