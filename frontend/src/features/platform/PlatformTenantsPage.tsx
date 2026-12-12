import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { RefreshCw, ShieldAlert, ShieldCheck } from 'lucide-react';
import { reportingApi, type PlatformShopDto } from '@/domains/reporting';
import { AuditConfirmDialog, FilterToolbar, PageHeader } from '@/shared/patterns';
import { Badge, Button, DataTable, useToast, type DataTableColumn } from '@/shared/ui';
import { formatDateVi } from '@/shared/utils';

export const PlatformTenantsPage: React.FC = () => {
  const { toast } = useToast();
  const [shops, setShops] = useState<PlatformShopDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [targetShop, setTargetShop] = useState<{
    shop: PlatformShopDto;
    nextStatus: 'ACTIVE' | 'SUSPENDED';
  } | null>(null);
  const [isUpdating, setIsUpdating] = useState(false);

  const loadShops = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.listPlatformShops();
      setShops(data);
    } catch (err) {
      toast.error('Không thể tải danh sách cửa hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    loadShops();
  }, [loadShops]);

  const filteredShops = useMemo(() => {
    const q = search.trim().toLowerCase();
    return shops.filter((s) => {
      if (statusFilter === 'ACTIVE' && s.status === 'SUSPENDED') return false;
      if (statusFilter === 'SUSPENDED' && s.status !== 'SUSPENDED') return false;
      if (!q) return true;
      return (
        s.name.toLowerCase().includes(q) ||
        s.slug.toLowerCase().includes(q) ||
        s.ownerEmail.toLowerCase().includes(q)
      );
    });
  }, [search, shops, statusFilter]);

  const handleConfirmStatusChange = async () => {
    if (!targetShop) return;
    setIsUpdating(true);
    try {
      const updated = await reportingApi.updatePlatformShopStatus(
        targetShop.shop.id,
        targetShop.nextStatus
      );
      setShops((prev) => prev.map((s) => (s.id === updated.id ? updated : s)));
      toast.success(
        targetShop.nextStatus === 'SUSPENDED'
          ? `Đã đình chỉ hoạt động của ${updated.name}`
          : `Đã kích hoạt lại ${updated.name}`
      );
      setTargetShop(null);
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái cửa hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsUpdating(false);
    }
  };

  const columns: DataTableColumn<PlatformShopDto>[] = [
    {
      id: 'shop',
      header: 'Cửa hàng',
      isMobilePrimary: true,
      cell: (row) => (
        <div>
          <p className="text-xs font-semibold text-ink">{row.name}</p>
          <p className="font-mono text-[11px] text-ink-muted">/shop/{row.slug}</p>
        </div>
      ),
    },
    {
      id: 'owner',
      header: 'Chủ sở hữu',
      cell: (row) => (
        <div>
          <p className="text-xs font-medium text-ink">{row.ownerDisplayName}</p>
          <p className="text-[11px] text-ink-muted">{row.ownerEmail}</p>
        </div>
      ),
    },
    {
      id: 'quota',
      header: 'Gói & Hạn mức',
      cell: (row) => (
        <div className="space-y-0.5 text-xs">
          <Badge tone="neutral" size="sm">
            {row.planCode}
          </Badge>
          <p className="font-mono text-[11px] text-ink-muted tabular-nums">
            SP {row.productUsed}/{row.productLimit} · NV {row.staffUsed}/{row.staffLimit}
          </p>
        </div>
      ),
    },
    {
      id: 'created',
      header: 'Ngày tạo',
      cell: (row) => (
        <span className="font-mono text-xs text-ink-muted tabular-nums">
          {formatDateVi(row.createdAt)}
        </span>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => (
        <Badge tone={row.status === 'SUSPENDED' ? 'danger' : 'success'} size="sm" withDot>
          {row.status === 'SUSPENDED' ? 'SUSPENDED' : 'ACTIVE'}
        </Badge>
      ),
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      cell: (row) =>
        row.status === 'SUSPENDED' ? (
          <Button
            variant="outline"
            size="sm"
            leftIcon={<ShieldCheck className="w-3.5 h-3.5" />}
            onClick={() => setTargetShop({ shop: row, nextStatus: 'ACTIVE' })}
          >
            Kích hoạt lại
          </Button>
        ) : (
          <Button
            variant="destructive"
            size="sm"
            leftIcon={<ShieldAlert className="w-3.5 h-3.5" />}
            onClick={() => setTargetShop({ shop: row, nextStatus: 'SUSPENDED' })}
          >
            Đình chỉ
          </Button>
        ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Quản lý Cửa hàng Đối tác (Tenants)"
        subtitle="Kiểm soát trạng thái hoạt động ACTIVE / SUSPENDED và hạn mức nhân sự, sản phẩm của từng cửa hàng."
        actions={
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            onClick={loadShops}
            disabled={isLoading}
          >
            Làm mới
          </Button>
        }
      />

      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder="Tìm tên cửa hàng, slug hoặc email chủ shop..."
        filters={[
          { id: 'ALL', label: 'Tất cả', count: shops.length },
          {
            id: 'ACTIVE',
            label: 'Đang hoạt động',
            count: shops.filter((s) => s.status !== 'SUSPENDED').length,
          },
          {
            id: 'SUSPENDED',
            label: 'Đang đình chỉ',
            count: shops.filter((s) => s.status === 'SUSPENDED').length,
          },
        ]}
        activeFilterId={statusFilter}
        onFilterChange={setStatusFilter}
      />

      <DataTable
        columns={columns}
        data={filteredShops}
        getRowKey={(r) => r.id}
        isLoading={isLoading}
        emptyTitle="Không tìm thấy cửa hàng nào"
      />

      <AuditConfirmDialog
        isOpen={Boolean(targetShop)}
        onClose={() => setTargetShop(null)}
        onConfirm={() => handleConfirmStatusChange()}
        isLoading={isUpdating}
        variant={targetShop?.nextStatus === 'SUSPENDED' ? 'danger' : 'warning'}
        title={
          targetShop?.nextStatus === 'SUSPENDED'
            ? `Đình chỉ cửa hàng ${targetShop.shop.name}?`
            : `Kích hoạt lại cửa hàng ${targetShop?.shop.name}?`
        }
        description={
          targetShop?.nextStatus === 'SUSPENDED'
            ? 'Storefront công khai sẽ tạm khóa và nhân sự shop không thể tạo giao dịch mới cho đến khi được kích hoạt lại.'
            : 'Cửa hàng sẽ khôi phục quyền truy cập Storefront và Dashboard ngay lập tức.'
        }
        confirmLabel={
          targetShop?.nextStatus === 'SUSPENDED' ? 'Xác nhận Đình chỉ' : 'Kích hoạt lại'
        }
      />
    </div>
  );
};
