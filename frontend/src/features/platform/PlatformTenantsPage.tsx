import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Eye, RefreshCw, ShieldAlert, ShieldCheck, Store } from 'lucide-react';
import { reportingApi, type PlatformShopDto } from '@/domains/reporting';
import { AuditConfirmDialog, FilterToolbar, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  DataTable,
  SegmentedControl,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateVi } from '@/shared/utils';
import {
  PlatformOwnerDetailDrawer,
  type OwnerGroupSummary,
} from './PlatformOwnerDetailDrawer';
import { PlatformTenantDetailDrawer } from './PlatformTenantDetailDrawer';

export const PlatformTenantsPage: React.FC = () => {
  const { toast } = useToast();
  const [shops, setShops] = useState<PlatformShopDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [viewMode, setViewMode] = useState<'OWNERS' | 'SHOPS'>('OWNERS');
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [targetShop, setTargetShop] = useState<{
    shop: PlatformShopDto;
    nextStatus: 'ACTIVE' | 'SUSPENDED';
  } | null>(null);
  const [detailShopId, setDetailShopId] = useState<string | null>(null);
  const [selectedOwnerId, setSelectedOwnerId] = useState<string | null>(null);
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
        s.ownerDisplayName.toLowerCase().includes(q) ||
        s.ownerEmail.toLowerCase().includes(q)
      );
    });
  }, [search, shops, statusFilter]);

  const ownerGroups = useMemo<OwnerGroupSummary[]>(() => {
    const byOwner = new Map<string, PlatformShopDto[]>();
    for (const s of shops) {
      const key = s.ownerUserId || s.ownerEmail;
      const list = byOwner.get(key);
      if (list) list.push(s);
      else byOwner.set(key, [s]);
    }
    return Array.from(byOwner.entries())
      .map(([ownerUserId, ownerShops]) => {
        const sorted = [...ownerShops].sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        const first = sorted[0];
        const activeCount = sorted.filter((s) => s.status !== 'SUSPENDED').length;
        const suspendedCount = sorted.length - activeCount;
        const plans = Array.from(new Set(sorted.map((s) => s.planCode)));
        return {
          ownerUserId,
          ownerDisplayName: first.ownerDisplayName,
          ownerEmail: first.ownerEmail,
          shops: sorted,
          activeCount,
          suspendedCount,
          totalProductsUsed: sorted.reduce((sum, s) => sum + (s.productUsed || 0), 0),
          totalStaffUsed: sorted.reduce((sum, s) => sum + (s.staffUsed || 0), 0),
          plans,
          latestCreatedAt: first.createdAt,
        };
      })
      .sort((a, b) => b.latestCreatedAt.localeCompare(a.latestCreatedAt));
  }, [shops]);

  const filteredOwners = useMemo(() => {
    const q = search.trim().toLowerCase();
    return ownerGroups.filter((o) => {
      if (statusFilter === 'ACTIVE' && o.activeCount === 0) return false;
      if (statusFilter === 'SUSPENDED' && o.suspendedCount === 0) return false;
      if (!q) return true;
      return (
        o.ownerDisplayName.toLowerCase().includes(q) ||
        o.ownerEmail.toLowerCase().includes(q) ||
        o.shops.some(
          (s) => s.name.toLowerCase().includes(q) || s.slug.toLowerCase().includes(q)
        )
      );
    });
  }, [ownerGroups, search, statusFilter]);

  const selectedOwner = useMemo(
    () => ownerGroups.find((o) => o.ownerUserId === selectedOwnerId) || null,
    [ownerGroups, selectedOwnerId]
  );

  const handleConfirmStatusChange = async (reason?: string) => {
    if (!targetShop) return;
    setIsUpdating(true);
    try {
      const updated = await reportingApi.updatePlatformShopStatus(
        targetShop.shop.id,
        targetShop.nextStatus,
        reason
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
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            setSelectedOwnerId(row.ownerUserId || row.ownerEmail);
          }}
          className="text-left group cursor-pointer"
        >
          <p className="text-xs font-medium text-ink group-hover:text-primary group-hover:underline">
            {row.ownerDisplayName}
          </p>
          <p className="text-[11px] text-ink-muted">{row.ownerEmail}</p>
        </button>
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
      cell: (row) => (
        <div className="flex items-center justify-end gap-2">
          <Button
            variant="ghost"
            size="sm"
            leftIcon={<Eye className="w-3.5 h-3.5" />}
            onClick={() => setDetailShopId(row.id)}
          >
            Chi tiết
          </Button>
          {row.status === 'SUSPENDED' ? (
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
          )}
        </div>
      ),
    },
  ];

  const ownerColumns: DataTableColumn<OwnerGroupSummary>[] = [
    {
      id: 'owner',
      header: 'Chủ sở hữu',
      isMobilePrimary: true,
      cell: (o) => (
        <div>
          <p className="text-xs font-semibold text-ink">{o.ownerDisplayName}</p>
          <p className="text-[11px] text-ink-muted">{o.ownerEmail}</p>
        </div>
      ),
    },
    {
      id: 'shopsCount',
      header: 'Cửa hàng quản lý',
      cell: (o) => (
        <div className="flex flex-wrap items-center gap-1.5">
          <Badge tone="info" size="sm">
            {o.shops.length} cửa hàng
          </Badge>
          {o.suspendedCount > 0 && (
            <Badge tone="danger" size="sm">
              {o.suspendedCount} đình chỉ
            </Badge>
          )}
        </div>
      ),
    },
    {
      id: 'plans',
      header: 'Gói đang dùng',
      cell: (o) => (
        <div className="flex flex-wrap items-center gap-1">
          {o.plans.map((p) => (
            <Badge key={p} tone="neutral" size="sm">
              {p}
            </Badge>
          ))}
        </div>
      ),
    },
    {
      id: 'usage',
      header: 'Tổng quy mô',
      cell: (o) => (
        <span className="font-mono text-xs text-ink-muted tabular-nums">
          {o.totalProductsUsed} SP · {o.totalStaffUsed} NV
        </span>
      ),
    },
    {
      id: 'latest',
      header: 'Shop mới nhất',
      cell: (o) => (
        <span className="font-mono text-xs text-ink-muted tabular-nums">
          {formatDateVi(o.latestCreatedAt)}
        </span>
      ),
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      cell: (o) => (
        <Button
          variant="outline"
          size="sm"
          leftIcon={<Store className="w-3.5 h-3.5" />}
          onClick={(e) => {
            e.stopPropagation();
            setSelectedOwnerId(o.ownerUserId);
          }}
        >
          Xem {o.shops.length} shop
        </Button>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Quản lý Chủ shop & Cửa hàng (Tenants)"
        subtitle="Gom nhóm theo từng chủ sở hữu hoặc xem toàn bộ cửa hàng để kiểm soát trạng thái ACTIVE / SUSPENDED và hạn mức."
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <SegmentedControl
              ariaLabel="Chế độ xem danh sách đối tác"
              size="sm"
              value={viewMode}
              onChange={(v) => setViewMode(v as 'OWNERS' | 'SHOPS')}
              options={[
                { value: 'OWNERS', label: 'Theo Chủ sở hữu', count: ownerGroups.length },
                { value: 'SHOPS', label: 'Theo Cửa hàng', count: shops.length },
              ]}
            />
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={loadShops}
              disabled={isLoading}
            >
              Làm mới
            </Button>
          </div>
        }
      />

      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder={
          viewMode === 'OWNERS'
            ? 'Tìm tên chủ shop, email hoặc tên/slug cửa hàng...'
            : 'Tìm tên cửa hàng, slug hoặc email chủ shop...'
        }
        filters={
          viewMode === 'OWNERS'
            ? [
                { id: 'ALL', label: 'Tất cả chủ shop', count: ownerGroups.length },
                {
                  id: 'ACTIVE',
                  label: 'Có shop hoạt động',
                  count: ownerGroups.filter((o) => o.activeCount > 0).length,
                },
                {
                  id: 'SUSPENDED',
                  label: 'Có shop đình chỉ',
                  count: ownerGroups.filter((o) => o.suspendedCount > 0).length,
                },
              ]
            : [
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
              ]
        }
        activeFilterId={statusFilter}
        onFilterChange={setStatusFilter}
      />

      {viewMode === 'OWNERS' ? (
        <DataTable
          columns={ownerColumns}
          data={filteredOwners}
          getRowKey={(o) => o.ownerUserId}
          onRowClick={(o) => setSelectedOwnerId(o.ownerUserId)}
          isLoading={isLoading}
          emptyTitle="Không tìm thấy chủ sở hữu nào"
        />
      ) : (
        <DataTable
          columns={columns}
          data={filteredShops}
          getRowKey={(r) => r.id}
          onRowClick={(r) => setDetailShopId(r.id)}
          isLoading={isLoading}
          emptyTitle="Không tìm thấy cửa hàng nào"
        />
      )}

      <PlatformOwnerDetailDrawer
        owner={selectedOwner}
        onClose={() => setSelectedOwnerId(null)}
        onInspectShop={(shopId) => setDetailShopId(shopId)}
        onToggleShopStatus={(shop, nextStatus) => setTargetShop({ shop, nextStatus })}
      />

      <PlatformTenantDetailDrawer
        shopId={detailShopId}
        onClose={() => setDetailShopId(null)}
        onUpdated={loadShops}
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
