import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowRight, Building2, CheckCircle2, RefreshCw, ShieldAlert, Store } from 'lucide-react';
import { reportingApi, type PlatformShopDto } from '@/domains/reporting';
import { PageHeader } from '@/shared/patterns';
import { Badge, Button, Card, CardContent, DataTable, LoadingState, useToast, type DataTableColumn } from '@/shared/ui';

export const PlatformOverviewPage: React.FC = () => {
  const { toast } = useToast();
  const [shops, setShops] = useState<PlatformShopDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const loadShops = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.listPlatformShops();
      setShops(data);
    } catch (err) {
      toast.error('Không thể tải danh sách cửa hàng trên sàn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [toast]);

  useEffect(() => {
    loadShops();
  }, [loadShops]);

  const activeCount = shops.filter((s) => s.status !== 'SUSPENDED').length;
  const trialCount = shops.filter((s) => s.planCode === 'TRIAL').length;
  const suspendedCount = shops.filter((s) => s.status === 'SUSPENDED').length;

  const columns: DataTableColumn<PlatformShopDto>[] = [
    {
      id: 'name',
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
      id: 'plan',
      header: 'Gói & Hạn mức',
      cell: (row) => (
        <div className="space-y-0.5 text-xs">
          <Badge tone="neutral" size="sm">
            {row.planCode}
          </Badge>
          <p className="font-mono text-[11px] text-ink-muted tabular-nums">
            SP: {row.productUsed}/{row.productLimit} · NV: {row.staffUsed}/{row.staffLimit}
          </p>
        </div>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => (
        <Badge tone={row.status === 'SUSPENDED' ? 'danger' : 'success'} size="sm" withDot>
          {row.status === 'SUSPENDED' ? 'Đình chỉ' : 'Hoạt động'}
        </Badge>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Tổng quan Nền tảng DịpXinh"
        subtitle="Theo dõi các cửa hàng đối tác (tenants), trạng thái hoạt động ACTIVE / SUSPENDED và hạn mức gói SaaS."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={loadShops}
              disabled={isLoading}
            >
              Làm mới
            </Button>
            <Link to="/platform/shops">
              <Button variant="primary" size="sm" rightIcon={<ArrowRight className="w-3.5 h-3.5" />}>
                Quản lý cửa hàng
              </Button>
            </Link>
          </div>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <Card>
          <CardContent className="p-5 space-y-2">
            <div className="flex items-center justify-between text-xs text-ink-muted">
              <span>Tổng cửa hàng (Tenants)</span>
              <Building2 className="w-4 h-4 text-primary" />
            </div>
            <strong className="font-mono text-2xl font-bold text-ink block tabular-nums">
              {shops.length}
            </strong>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 space-y-2">
            <div className="flex items-center justify-between text-xs text-ink-muted">
              <span>Đang hoạt động</span>
              <CheckCircle2 className="w-4 h-4 text-status-success" />
            </div>
            <strong className="font-mono text-2xl font-bold text-status-success-text block tabular-nums">
              {activeCount}
            </strong>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 space-y-2">
            <div className="flex items-center justify-between text-xs text-ink-muted">
              <span>Đang dùng thử (Trial)</span>
              <Store className="w-4 h-4 text-status-info" />
            </div>
            <strong className="font-mono text-2xl font-bold text-ink block tabular-nums">
              {trialCount}
            </strong>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 space-y-2">
            <div className="flex items-center justify-between text-xs text-ink-muted">
              <span>Đang đình chỉ</span>
              <ShieldAlert className="w-4 h-4 text-status-danger" />
            </div>
            <strong className="font-mono text-2xl font-bold text-status-danger-text block tabular-nums">
              {suspendedCount}
            </strong>
          </CardContent>
        </Card>
      </div>

      {isLoading ? (
        <LoadingState message="Đang tải danh sách cửa hàng..." />
      ) : (
        <DataTable
          columns={columns}
          data={shops.slice(0, 10)}
          getRowKey={(r) => r.id}
          emptyTitle="Chưa có cửa hàng nào đăng ký"
        />
      )}
    </div>
  );
};
