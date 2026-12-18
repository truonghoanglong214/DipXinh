import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowRight,
  Building2,
  MailWarning,
  RefreshCw,
  ShoppingBag,
  TrendingUp,
  Vault,
} from 'lucide-react';
import {
  reportingApi,
  type Granularity,
  type PlatformOverviewDto,
} from '@/domains/reporting';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  DataTable,
  LoadingState,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import {
  DateRangePresets,
  DonutChart,
  KpiTrendCard,
  QuotaBar,
  StackedBarChart,
} from '@/shared/ui/charts';
import { formatCompactVnd, formatVnd, getLocalDateString } from '@/shared/utils';
import { PlatformTenantDetailDrawer } from './PlatformTenantDetailDrawer';

function getDefault30DayRange() {
  const to = new Date();
  const from = new Date(to);
  from.setDate(from.getDate() - 29);
  return {
    from: getLocalDateString(from),
    to: getLocalDateString(to),
  };
}

function formatBucketLabel(bucket: string, granularity: Granularity): string {
  if (granularity === 'MONTH') return bucket.slice(0, 7);
  return `${bucket.slice(8, 10)}/${bucket.slice(5, 7)}`;
}

const PLAN_COLORS: Record<string, string> = {
  TRIAL: 'var(--color-accent)',
  PRO: 'var(--color-primary)',
  ENTERPRISE: 'var(--color-status-info)',
};

export const PlatformOverviewPage: React.FC = () => {
  const { toast } = useToast();
  const defaults = getDefault30DayRange();
  const [fromDate, setFromDate] = useState(defaults.from);
  const [toDate, setToDate] = useState(defaults.to);
  const [granularity, setGranularity] = useState<Granularity>('DAY');
  const [overview, setOverview] = useState<PlatformOverviewDto | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [selectedShopId, setSelectedShopId] = useState<string | null>(null);

  const loadOverview = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.getPlatformOverview({
        from: fromDate,
        to: toDate,
        granularity,
      });
      setOverview(data);
    } catch (err) {
      toast.error('Không thể tải báo cáo tổng quan nền tảng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [fromDate, granularity, toDate, toast]);

  useEffect(() => {
    loadOverview();
  }, [loadOverview]);

  const gmvSeriesData = useMemo(() => {
    if (!overview) return [];
    return overview.timeSeries.map((pt) => ({
      label: formatBucketLabel(pt.bucket, overview.granularity),
      values: {
        rentalGmv: pt.rentalGmv,
        saleGmv: pt.saleGmv,
      },
    }));
  }, [overview]);

  const planSegments = useMemo(() => {
    if (!overview) return [];
    return overview.planDistribution.map((p, idx) => ({
      key: p.planCode,
      label: `${p.planName} (${p.planCode})`,
      value: p.shopCount,
      color:
        PLAN_COLORS[p.planCode] ??
        (idx % 2 === 0 ? 'var(--color-status-success)' : 'var(--color-status-warning)'),
    }));
  }, [overview]);

  const topShopColumns: DataTableColumn<PlatformOverviewDto['topShops'][number]>[] = [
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
      id: 'plan',
      header: 'Gói',
      cell: (row) => (
        <Badge tone="neutral" size="sm">
          {row.planCode}
        </Badge>
      ),
    },
    {
      id: 'orders',
      header: 'Đơn',
      align: 'right',
      cell: (row) => (
        <span className="font-mono text-xs tabular-nums text-ink-muted">
          {row.ordersCount}
        </span>
      ),
    },
    {
      id: 'gmv',
      header: 'GMV kỳ này',
      align: 'right',
      isMobileAction: true,
      cell: (row) => (
        <span className="font-mono text-xs font-semibold tabular-nums text-primary">
          {formatVnd(row.gmv)}
        </span>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Tổng quan Nền tảng DịpXinh"
        subtitle="Theo dõi GMV toàn sàn, tăng trưởng cửa hàng (tenants), phân bổ gói SaaS và sức khỏe hệ thống."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
              onClick={loadOverview}
              disabled={isLoading}
            >
              Làm mới
            </Button>
            <Link to="/platform/shops">
              <Button variant="primary" size="sm" rightIcon={<ArrowRight className="h-3.5 w-3.5" />}>
                Quản lý cửa hàng
              </Button>
            </Link>
          </div>
        }
      />

      <DateRangePresets
        from={fromDate}
        to={toDate}
        granularity={granularity}
        onChange={(next) => {
          setFromDate(next.from);
          setToDate(next.to);
          setGranularity(next.granularity);
        }}
      />

      {isLoading || !overview ? (
        <LoadingState message="Đang tổng hợp số liệu toàn nền tảng..." />
      ) : (
        <div className="space-y-6">
          {/* Tier 1: 4 Executive KPI Cards */}
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <KpiTrendCard
              label="Tổng GMV toàn sàn"
              value={formatVnd(overview.kpis.totalGmv)}
              subtext={`Thuê ${formatCompactVnd(overview.kpis.rentalGmv)} · Bán ${formatCompactVnd(overview.kpis.saleGmv)}`}
              deltaPercent={overview.kpis.gmvDeltaPercent}
              icon={<TrendingUp className="h-4 w-4" />}
            />

            <KpiTrendCard
              label="Cửa hàng (Tenants)"
              value={`${overview.kpis.activeShops} / ${overview.kpis.totalShops}`}
              subtext={`+${overview.kpis.newShopsInPeriod} mới · ${overview.kpis.trialShops} Trial · ${overview.kpis.suspendedShops} Đình chỉ`}
              deltaPercent={overview.kpis.newShopsDeltaPercent}
              tone="info"
              icon={<Building2 className="h-4 w-4" />}
            />

            <KpiTrendCard
              label="Tổng đơn hàng toàn sàn"
              value={String(overview.kpis.totalOrders)}
              subtext={`${overview.kpis.rentalOrders} đơn thuê · ${overview.kpis.saleOrders} đơn bán`}
              deltaPercent={overview.kpis.ordersDeltaPercent}
              tone="success"
              icon={<ShoppingBag className="h-4 w-4" />}
            />

            <Card className="h-full border-border-default bg-surface">
              <CardContent className="flex h-full flex-col justify-between gap-3 p-5">
                <div className="flex items-start justify-between gap-3">
                  <div>
                    <p className="text-xs font-medium uppercase tracking-wider text-ink-subtle">
                      Quỹ cọc & Sức khỏe Email
                    </p>
                    <p className="mt-2 font-mono text-2xl font-semibold tabular-nums text-ink">
                      {formatVnd(overview.kpis.heldDepositsTotal)}
                    </p>
                  </div>
                  <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-status-warning-border bg-status-warning-soft text-status-warning">
                    <Vault className="h-4 w-4" aria-hidden="true" />
                  </div>
                </div>
                <div className="flex items-center justify-between gap-2 pt-1">
                  <span className="text-xs text-ink-muted">
                    Outbox chờ: {overview.kpis.outboxPendingCount}
                  </span>
                  <Link to="/platform/system">
                    <Badge
                      tone={overview.kpis.outboxFailedCount > 0 ? 'danger' : 'success'}
                      size="sm"
                      className="cursor-pointer gap-1"
                    >
                      {overview.kpis.outboxFailedCount > 0 ? (
                        <MailWarning className="h-3 w-3" aria-hidden="true" />
                      ) : null}
                      Outbox lỗi: {overview.kpis.outboxFailedCount}
                    </Badge>
                  </Link>
                </div>
              </CardContent>
            </Card>
          </div>

          {/* Tier 2: Visual Analytics */}
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
            <Card className="border-border-default bg-surface lg:col-span-8">
              <CardContent className="space-y-4 p-5">
                <div>
                  <h2 className="text-sm font-semibold text-ink">
                    Tăng trưởng GMV toàn sàn (Thuê vs Bán)
                  </h2>
                  <p className="mt-0.5 text-xs text-ink-muted">
                    Không tính tiền cọc thế chân. Múi giờ chuẩn {overview.timeZone}.
                  </p>
                </div>
                <StackedBarChart
                  data={gmvSeriesData}
                  series={[
                    { key: 'rentalGmv', label: 'GMV Cho thuê', color: 'var(--color-primary)' },
                    { key: 'saleGmv', label: 'GMV Bán lẻ', color: 'var(--color-status-info)' },
                  ]}
                />
              </CardContent>
            </Card>

            <Card className="border-border-default bg-surface lg:col-span-4">
              <CardContent className="flex h-full flex-col justify-between gap-4 p-5">
                <div>
                  <h2 className="text-sm font-semibold text-ink">
                    Phân bổ gói SaaS
                  </h2>
                  <p className="mt-0.5 text-xs text-ink-muted">
                    Tỷ trọng cửa hàng theo gói đăng ký hiện tại.
                  </p>
                </div>
                <DonutChart
                  segments={planSegments}
                  centerLabel="Tenants"
                  centerValue={String(overview.kpis.totalShops)}
                  formatValue={(v) => `${v} shop`}
                />
              </CardContent>
            </Card>
          </div>

          {/* Tier 3: Top Shops & Quota Alerts */}
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
            <Card className="border-border-default bg-surface overflow-hidden lg:col-span-7">
              <CardContent className="space-y-3 p-5">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <h2 className="text-sm font-semibold text-ink">
                      Top cửa hàng doanh thu cao nhất
                    </h2>
                    <p className="mt-0.5 text-xs text-ink-muted">
                      Bấm vào từng dòng để xem chi tiết & nâng cấp gói SaaS.
                    </p>
                  </div>
                </div>
                <DataTable
                  data={overview.topShops}
                  columns={topShopColumns}
                  getRowKey={(r) => r.shopId}
                  onRowClick={(r) => setSelectedShopId(r.shopId)}
                  emptyTitle="Chưa có cửa hàng phát sinh GMV"
                />
              </CardContent>
            </Card>

            <Card className="border-border-default bg-surface lg:col-span-5">
              <CardContent className="space-y-4 p-5">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <h2 className="text-sm font-semibold text-ink">
                      Cảnh báo sắp chạm hạn mức (&ge; 80%)
                    </h2>
                    <p className="mt-0.5 text-xs text-ink-muted">
                      Các shop cần tư vấn nâng cấp lên gói cao hơn.
                    </p>
                  </div>
                  <AlertTriangle className="h-4 w-4 text-status-warning" aria-hidden="true" />
                </div>

                {overview.quotaAlerts.length === 0 ? (
                  <div className="rounded-xl border border-dashed border-border-default bg-surface-subtle/50 px-4 py-8 text-center text-xs text-ink-subtle">
                    Chưa có cửa hàng nào sử dụng quá 80% hạn mức sản phẩm hoặc nhân sự.
                  </div>
                ) : (
                  <div className="space-y-4">
                    {overview.quotaAlerts.map((alert) => (
                      <div
                        key={alert.shopId}
                        className="space-y-2.5 rounded-xl border border-border-subtle bg-surface-subtle/50 p-3.5"
                      >
                        <div className="flex items-center justify-between gap-2">
                          <div>
                            <p className="text-xs font-semibold text-ink">{alert.name}</p>
                            <p className="font-mono text-[11px] text-ink-subtle">
                              /shop/{alert.slug} · {alert.planCode}
                            </p>
                          </div>
                          <Button
                            variant="outline"
                            size="sm"
                            onClick={() => setSelectedShopId(alert.shopId)}
                          >
                            Nâng gói
                          </Button>
                        </div>
                        <QuotaBar
                          label="Sản phẩm"
                          used={alert.productUsed}
                          limit={alert.productLimit}
                        />
                        <QuotaBar
                          label="Nhân sự"
                          used={alert.staffUsed}
                          limit={alert.staffLimit}
                        />
                      </div>
                    ))}
                  </div>
                )}
              </CardContent>
            </Card>
          </div>
        </div>
      )}

      <PlatformTenantDetailDrawer
        shopId={selectedShopId}
        fromDate={fromDate}
        toDate={toDate}
        onClose={() => setSelectedShopId(null)}
        onUpdated={loadOverview}
      />
    </div>
  );
};
