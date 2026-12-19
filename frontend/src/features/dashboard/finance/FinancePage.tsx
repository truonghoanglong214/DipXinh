import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useOutletContext } from 'react-router-dom';
import { useGSAP } from '@gsap/react';
import gsap from 'gsap';
import {
  ArrowLeftRight,
  Clock,
  Landmark,
  RefreshCw,
  ShieldAlert,
  Sparkles,
  TrendingUp,
  Wallet,
} from 'lucide-react';
import {
  reportingApi,
  type Granularity,
  type ShopAnalyticsDto,
} from '@/domains/reporting';
import { ticketApi, type ShopAiInsightsDto } from '@/domains/support';
import type { Shop } from '@/domains/tenant';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  LoadingState,
  SegmentedControl,
  Tabs,
  useToast,
} from '@/shared/ui';
import {
  DateRangePresets,
  DonutChart,
  KpiTrendCard,
  StackedBarChart,
} from '@/shared/ui/charts';
import { formatCompactVnd, formatVnd, getLocalDateString } from '@/shared/utils';
import { CashflowLedgerSection } from './CashflowLedgerSection';
import { DepositRiskPanel } from './DepositRiskPanel';

function getDefaultMonthRange() {
  const to = getLocalDateString();
  const from = `${to.slice(0, 7)}-01`;
  return { from, to };
}

function formatBucketLabel(bucket: string, granularity: Granularity): string {
  if (granularity === 'MONTH') {
    return bucket.slice(0, 7);
  }
  return `${bucket.slice(8, 10)}/${bucket.slice(5, 7)}`;
}

export const FinancePage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { toast } = useToast();
  const kpiGridRef = useRef<HTMLDivElement>(null);

  const defaults = getDefaultMonthRange();
  const [fromDate, setFromDate] = useState(defaults.from);
  const [toDate, setToDate] = useState(defaults.to);
  const [granularity, setGranularity] = useState<Granularity>('DAY');
  const [activeTab, setActiveTab] = useState<'overview' | 'ledger'>('overview');
  const [chartMode, setChartMode] = useState<'revenue' | 'cashflow'>('revenue');
  const [topProductTab, setTopProductTab] = useState<'RENTAL' | 'SALE'>('RENTAL');

  const [analytics, setAnalytics] = useState<ShopAnalyticsDto | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [insights, setInsights] = useState<ShopAiInsightsDto | null>(null);
  const [insightsError, setInsightsError] = useState<string | null>(null);
  const [isLoadingInsights, setIsLoadingInsights] = useState(false);

  const handleGenerateInsights = useCallback(async () => {
    setIsLoadingInsights(true);
    setInsightsError(null);
    try {
      const result = await ticketApi.generateShopInsights(shop.id, fromDate, toDate);
      setInsights(result);
    } catch (err) {
      setInsights(null);
      setInsightsError(
        err instanceof Error
          ? err.message
          : 'Trợ lý AI hiện chưa được bật hoặc tạm thời gián đoạn.'
      );
    } finally {
      setIsLoadingInsights(false);
    }
  }, [fromDate, shop.id, toDate]);

  const loadAnalytics = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.getShopAnalytics(shop.id, {
        from: fromDate,
        to: toDate,
        granularity,
      });
      setAnalytics(data);
    } catch (err) {
      toast.error('Không thể tải phân tích tài chính', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [fromDate, granularity, shop.id, toDate, toast]);

  useEffect(() => {
    loadAnalytics();
  }, [loadAnalytics]);

  useGSAP(
    () => {
      if (!analytics || activeTab !== 'overview') return;
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      const cards = kpiGridRef.current?.querySelectorAll('[data-kpi-card]');
      if (!cards || cards.length === 0) return;
      gsap.fromTo(
        cards,
        { opacity: 0, y: 10 },
        { opacity: 1, y: 0, duration: 0.35, stagger: 0.05, ease: 'power2.out', clearProps: 'transform,opacity' }
      );
    },
    { scope: kpiGridRef, dependencies: [analytics, activeTab] }
  );

  const chartData = useMemo(() => {
    if (!analytics) return [];
    return analytics.timeSeries.map((pt) => {
      const values: Record<string, number> =
        chartMode === 'revenue'
          ? { rentalRevenue: pt.rentalRevenue, saleRevenue: pt.saleRevenue }
          : { cashIn: pt.cashIn, cashOut: pt.cashOut };
      return {
        label: formatBucketLabel(pt.bucket, analytics.granularity),
        values,
      };
    });
  }, [analytics, chartMode]);

  const topProductsFiltered = useMemo(() => {
    if (!analytics) return [];
    return analytics.topProducts.filter((p) => p.category === topProductTab);
  }, [analytics, topProductTab]);

  const channelSegments = useMemo(() => {
    if (!analytics) return [];
    return analytics.byChannel.map((ch) => ({
      key: ch.channel,
      label: ch.channel === 'STOREFRONT' ? 'Online (Storefront)' : 'Tại quầy (POS)',
      value: ch.revenue,
      color: ch.channel === 'STOREFRONT' ? 'var(--color-primary)' : 'var(--color-accent)',
    }));
  }, [analytics]);

  const sourceSegments = useMemo(() => {
    if (!analytics) return [];
    const s = analytics.bySource;
    return [
      { key: 'rentalBase', label: 'Tiền thuê gốc', value: s.rentalBase, color: 'var(--color-primary)' },
      { key: 'sale', label: 'Bán lẻ', value: s.sale, color: 'var(--color-status-info)' },
      { key: 'lateFee', label: 'Phí trả trễ', value: s.lateFee, color: 'var(--color-status-warning)' },
      { key: 'damageFee', label: 'Phí hư hỏng', value: s.damageFee, color: 'var(--color-status-danger)' },
    ];
  }, [analytics]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Tài chính, Dòng tiền & Đối soát"
        subtitle="Tách bạch Doanh thu thuần, Dòng tiền thực thu/chi (Cashflow) và Quỹ cọc thế chân đang giữ."
        actions={
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
            onClick={loadAnalytics}
            disabled={isLoading}
          >
            Làm mới
          </Button>
        }
      />

      <DateRangePresets
        from={fromDate}
        to={toDate}
        granularity={granularity}
        showGranularity={activeTab === 'overview'}
        onChange={(next) => {
          setFromDate(next.from);
          setToDate(next.to);
          setGranularity(next.granularity);
        }}
      />

      <Tabs
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as 'overview' | 'ledger')}
        items={[
          { id: 'overview', label: 'Tổng quan nguồn tiền' },
          { id: 'ledger', label: 'Sổ quỹ & Đối soát' },
        ]}
      />

      {activeTab === 'ledger' ? (
        <CashflowLedgerSection
          shopId={shop.id}
          shopSlug={shop.slug}
          fromDate={fromDate}
          toDate={toDate}
        />
      ) : isLoading || !analytics ? (
        <LoadingState message="Đang tổng hợp số liệu tài chính..." />
      ) : (
        <div className="space-y-6">
          {/* Tier 1: 4 Executive KPI Cards */}
          <div ref={kpiGridRef} className="grid grid-cols-1 gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <div data-kpi-card>
              <KpiTrendCard
                label="Doanh thu thuần"
                value={formatVnd(analytics.kpis.totalRevenue)}
                subtext={`Thuê ${formatCompactVnd(analytics.kpis.rentalRevenue)} · Bán ${formatCompactVnd(analytics.kpis.saleRevenue)}`}
                deltaPercent={analytics.kpis.totalRevenueDeltaPercent}
                icon={<TrendingUp className="h-4 w-4" />}
              />
            </div>

            <div data-kpi-card>
              <KpiTrendCard
                label="Thực thu ròng (Cashflow)"
                value={formatVnd(analytics.kpis.netCashflow)}
                subtext={`Thu ${formatCompactVnd(analytics.kpis.cashIn)} · Chi ${formatCompactVnd(analytics.kpis.cashOut)}`}
                deltaPercent={analytics.kpis.netCashflowDeltaPercent}
                tone="success"
                icon={<ArrowLeftRight className="h-4 w-4" />}
              />
            </div>

            <div data-kpi-card>
              <KpiTrendCard
                label="Quỹ cọc thế chân đang giữ"
                value={formatVnd(analytics.kpis.heldDeposits)}
                subtext={`${analytics.kpis.heldDepositOrdersCount} đơn · Dự kiến hoàn 7 ngày tới: ${formatCompactVnd(analytics.kpis.depositsDueNext7Days)}`}
                tone="warning"
                icon={<ShieldAlert className="h-4 w-4" />}
              />
            </div>

            <div data-kpi-card>
              <KpiTrendCard
                label="Công nợ & Đơn chờ duyệt"
                value={formatVnd(analytics.kpis.pendingReceivables)}
                subtext={`${analytics.kpis.totalOrdersCount} đơn · AOV ${formatCompactVnd(analytics.kpis.averageOrderValue)}`}
                deltaPercent={analytics.kpis.ordersDeltaPercent}
                tone="info"
                icon={<Clock className="h-4 w-4" />}
              />
            </div>
          </div>

          {/* AI Business Insights Card */}
          <Card className="border-primary-border bg-primary-soft/25">
            <CardContent className="p-5 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-2.5">
                  <div className="w-8 h-8 rounded-lg bg-primary text-primary-foreground flex items-center justify-center shrink-0">
                    <Sparkles className="w-4 h-4" />
                  </div>
                  <div>
                    <h2 className="text-sm font-semibold text-ink">AI Phân tích kinh doanh</h2>
                    <p className="text-xs text-ink-muted">
                      Nhận định cơ hội tăng trưởng & cảnh báo rủi ro cọc kỳ {fromDate} → {toDate}
                    </p>
                  </div>
                </div>
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<Sparkles className="w-3.5 h-3.5" />}
                  isLoading={isLoadingInsights}
                  onClick={handleGenerateInsights}
                >
                  {insights ? 'Phân tích lại' : 'Phân tích bằng AI'}
                </Button>
              </div>

              {insightsError && (
                <div className="p-3 rounded-lg border border-status-warning-border bg-status-warning-soft/60 text-xs text-status-warning-text">
                  {insightsError}
                </div>
              )}

              {insights && (
                <div className="space-y-3">
                  <p className="text-sm font-medium text-ink">{insights.headline}</p>
                  <div className="grid grid-cols-1 md:grid-cols-3 gap-3 text-xs">
                    <div className="p-3 rounded-lg bg-surface border border-border-default space-y-1.5">
                      <div className="font-semibold text-status-success-text">Điểm nổi bật</div>
                      <ul className="list-disc pl-4 space-y-1 text-ink">
                        {insights.highlights.map((h, i) => (
                          <li key={i}>{h}</li>
                        ))}
                      </ul>
                    </div>
                    <div className="p-3 rounded-lg bg-surface border border-border-default space-y-1.5">
                      <div className="font-semibold text-status-warning-text">Rủi ro cần lưu ý</div>
                      <ul className="list-disc pl-4 space-y-1 text-ink">
                        {insights.risks.map((r, i) => (
                          <li key={i}>{r}</li>
                        ))}
                      </ul>
                    </div>
                    <div className="p-3 rounded-lg bg-surface border border-border-default space-y-1.5">
                      <div className="font-semibold text-primary">Gợi ý hành động</div>
                      <ul className="list-disc pl-4 space-y-1 text-ink">
                        {insights.recommendedActions.map((a, i) => (
                          <li key={i}>{a}</li>
                        ))}
                      </ul>
                    </div>
                  </div>
                </div>
              )}
            </CardContent>
          </Card>

          {/* Tier 2: Visual Analytics Grid */}
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
            {/* Left 8 cols: StackedBarChart */}
            <Card className="border-border-default bg-surface lg:col-span-8">
              <CardContent className="space-y-4 p-5">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <h2 className="text-sm font-semibold text-ink">
                      {chartMode === 'revenue'
                        ? 'Biểu đồ Doanh thu (Cho thuê vs Bán lẻ)'
                        : 'Biểu đồ Dòng tiền (Tiền vào vs Tiền ra)'}
                    </h2>
                    <p className="mt-0.5 text-xs text-ink-muted">
                      {chartMode === 'revenue'
                        ? 'Không bao gồm tiền cọc thế chân. Tính theo múi giờ cửa hàng.'
                        : 'Bao gồm toàn bộ tiền thu vào (gồm cọc thế chân) và tiền hoàn ra.'}
                    </p>
                  </div>

                  <SegmentedControl
                    size="sm"
                    value={chartMode}
                    onChange={(v) => setChartMode(v as 'revenue' | 'cashflow')}
                    options={[
                      { value: 'revenue', label: 'Doanh thu' },
                      { value: 'cashflow', label: 'Dòng tiền' },
                    ]}
                  />
                </div>

                <StackedBarChart
                  data={chartData}
                  series={
                    chartMode === 'revenue'
                      ? [
                          { key: 'rentalRevenue', label: 'Cho thuê', color: 'var(--color-primary)' },
                          { key: 'saleRevenue', label: 'Bán lẻ', color: 'var(--color-status-info)' },
                        ]
                      : [
                          { key: 'cashIn', label: 'Tiền vào (+)', color: 'var(--color-status-success)' },
                          { key: 'cashOut', label: 'Tiền ra (-)', color: 'var(--color-status-danger)' },
                        ]
                  }
                />
              </CardContent>
            </Card>

            {/* Right 4 cols: Payment Method Reconciliation & Channel Donut */}
            <div className="flex flex-col gap-5 lg:col-span-4">
              <Card className="border-border-default bg-surface">
                <CardContent className="space-y-3 p-5">
                  <div className="flex items-center justify-between">
                    <h2 className="text-sm font-semibold text-ink">
                      Đối soát két & ngân hàng
                    </h2>
                    <Landmark className="h-4 w-4 text-ink-subtle" aria-hidden="true" />
                  </div>

                  <div className="space-y-2.5">
                    {analytics.byPaymentMethod.map((pm) => (
                      <div
                        key={pm.method}
                        className="rounded-xl border border-border-subtle bg-surface-subtle/60 p-3"
                      >
                        <div className="flex items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <Wallet className="h-3.5 w-3.5 text-primary" aria-hidden="true" />
                            <span className="text-xs font-semibold text-ink">
                              {pm.method === 'BANK_TRANSFER' ? 'Chuyển khoản' : 'Tiền mặt'}
                            </span>
                          </div>
                          <span className="font-mono text-xs font-semibold tabular-nums text-primary">
                            Ròng {formatVnd(pm.netAmount)}
                          </span>
                        </div>
                        <div className="mt-2 flex items-center justify-between font-mono text-[11px] tabular-nums text-ink-muted">
                          <span>Thu +{formatCompactVnd(pm.cashIn)}</span>
                          <span>Chi -{formatCompactVnd(pm.cashOut)}</span>
                          <span>{pm.txCount} GD</span>
                        </div>
                      </div>
                    ))}
                  </div>
                </CardContent>
              </Card>

              <Card className="border-border-default bg-surface">
                <CardContent className="space-y-4 p-5">
                  <h2 className="text-sm font-semibold text-ink">
                    Cơ cấu kênh & nguồn thu
                  </h2>
                  <DonutChart
                    segments={channelSegments}
                    centerLabel="Tổng thu"
                    centerValue={formatCompactVnd(analytics.kpis.totalRevenue)}
                  />
                  <div className="border-t border-border-subtle pt-3">
                    <DonutChart
                      segments={sourceSegments}
                      centerLabel="Nguồn thu"
                      centerValue={formatCompactVnd(analytics.kpis.totalRevenue)}
                    />
                  </div>
                </CardContent>
              </Card>
            </div>
          </div>

          {/* Tier 3: Operational Money & Merchandising */}
          <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
            <div className="lg:col-span-6">
              <DepositRiskPanel shopSlug={shop.slug} orders={analytics.depositRiskOrders} />
            </div>

            <div className="lg:col-span-6">
              <Card className="h-full border-border-default bg-surface">
                <CardContent className="flex h-full flex-col gap-4 p-5">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <h2 className="text-sm font-semibold text-ink">
                        Top sản phẩm sinh lời
                      </h2>
                      <p className="mt-0.5 text-xs text-ink-muted">
                        Xếp hạng theo doanh thu phát sinh trong kỳ đã chọn.
                      </p>
                    </div>
                    <SegmentedControl
                      size="sm"
                      value={topProductTab}
                      onChange={(v) => setTopProductTab(v as 'RENTAL' | 'SALE')}
                      options={[
                        { value: 'RENTAL', label: 'Cho thuê' },
                        { value: 'SALE', label: 'Bán lẻ' },
                      ]}
                    />
                  </div>

                  {topProductsFiltered.length === 0 ? (
                    <div className="flex flex-1 items-center justify-center rounded-xl border border-dashed border-border-default bg-surface-subtle/50 px-4 py-8 text-center text-xs text-ink-subtle">
                      Chưa có sản phẩm {topProductTab === 'RENTAL' ? 'cho thuê' : 'bán lẻ'} phát sinh doanh thu trong kỳ này.
                    </div>
                  ) : (
                    <div className="divide-y divide-border-subtle">
                      {topProductsFiltered.map((item, idx) => (
                        <div
                          key={item.productId}
                          className="flex items-center justify-between gap-3 py-3 first:pt-0 last:pb-0"
                        >
                          <div className="flex min-w-0 items-center gap-3">
                            <span className="flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-surface-subtle font-mono text-xs font-semibold text-ink-muted">
                              {idx + 1}
                            </span>
                            <div className="min-w-0">
                              <p className="truncate text-sm font-medium text-ink">
                                {item.productTitle}
                              </p>
                              <p className="text-[11px] text-ink-subtle">
                                {item.quantity} lượt/chiếc · {item.ordersCount} đơn
                              </p>
                            </div>
                          </div>
                          <Badge tone="neutral" className="shrink-0 font-mono tabular-nums">
                            {formatVnd(item.revenue)}
                          </Badge>
                        </div>
                      ))}
                    </div>
                  )}
                </CardContent>
              </Card>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};
