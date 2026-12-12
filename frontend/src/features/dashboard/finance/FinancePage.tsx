import React, { useCallback, useEffect, useState } from 'react';
import { Link, useOutletContext } from 'react-router-dom';
import {
  ArrowRight,
  CalendarClock,
  RefreshCw,
  ShoppingBag,
  Sparkles,
  Wallet,
} from 'lucide-react';
import { reportingApi, type ShopReportSummaryDto } from '@/domains/reporting';
import type { Shop } from '@/shared/model/domain';
import { MoneySummaryList, PageHeader } from '@/shared/patterns';
import { Badge, Button, Card, CardContent, FormField, Input, LoadingState, useToast } from '@/shared/ui';
import { formatDateTimeVi, formatTimeVi, formatVnd } from '@/shared/utils';

function getMonthBounds() {
  const now = new Date();
  const to = now.toISOString().slice(0, 10);
  const from = `${to.slice(0, 7)}-01`;
  return { from, to };
}

export const FinancePage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { toast } = useToast();

  const defaults = getMonthBounds();
  const [fromDate, setFromDate] = useState(defaults.from);
  const [toDate, setToDate] = useState(defaults.to);
  const [summary, setSummary] = useState<ShopReportSummaryDto | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  const loadSummary = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.getSummary(shop.id, {
        from: fromDate || undefined,
        to: toDate || undefined,
      });
      setSummary(data);
    } catch (err) {
      toast.error('Không thể tải báo cáo tài chính', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [fromDate, shop.id, toDate, toast]);

  useEffect(() => {
    loadSummary();
  }, [loadSummary]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Tài chính, Tiền cọc & Doanh thu"
        subtitle="Tổng hợp doanh thu cho thuê, doanh thu bán hàng, tiền cọc thế chân đang giữ và tác vụ trong ngày."
        actions={
          <div className="flex flex-wrap items-end gap-2">
            <FormField label="Từ ngày">
              <Input
                type="date"
                sizeVariant="sm"
                value={fromDate}
                onChange={(e) => setFromDate(e.target.value)}
              />
            </FormField>
            <FormField label="Đến ngày">
              <Input
                type="date"
                sizeVariant="sm"
                value={toDate}
                onChange={(e) => setToDate(e.target.value)}
              />
            </FormField>
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={loadSummary}
              disabled={isLoading}
            >
              Cập nhật
            </Button>
          </div>
        }
      />

      {isLoading || !summary ? (
        <LoadingState message="Đang tổng hợp số liệu tài chính..." />
      ) : (
        <>
          {/* 4 KPI Cards */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <Card>
              <CardContent className="p-5 space-y-2">
                <div className="flex items-center justify-between text-xs text-ink-muted">
                  <span>Tổng doanh thu thực thu</span>
                  <Wallet className="w-4 h-4 text-primary" />
                </div>
                <strong className="font-mono text-2xl font-bold text-primary block tabular-nums">
                  {formatVnd(summary.totalRevenue)}
                </strong>
                <span className="text-[11px] text-ink-muted block">
                  Kỳ {summary.fromDate} → {summary.toDate}
                </span>
              </CardContent>
            </Card>

            <Card>
              <CardContent className="p-5 space-y-2">
                <div className="flex items-center justify-between text-xs text-ink-muted">
                  <span>Doanh thu Cho thuê</span>
                  <Sparkles className="w-4 h-4 text-status-info" />
                </div>
                <strong className="font-mono text-2xl font-bold text-ink block tabular-nums">
                  {formatVnd(summary.rentalRevenue)}
                </strong>
                <span className="text-[11px] text-ink-muted block">
                  {summary.rentalOrdersCount} đơn (gồm phí trễ & hư hỏng)
                </span>
              </CardContent>
            </Card>

            <Card>
              <CardContent className="p-5 space-y-2">
                <div className="flex items-center justify-between text-xs text-ink-muted">
                  <span>Doanh thu Bán hàng</span>
                  <ShoppingBag className="w-4 h-4 text-status-success" />
                </div>
                <strong className="font-mono text-2xl font-bold text-ink block tabular-nums">
                  {formatVnd(summary.saleRevenue)}
                </strong>
                <span className="text-[11px] text-ink-muted block">
                  {summary.saleOrdersCount} đơn đã thanh toán
                </span>
              </CardContent>
            </Card>

            <Card>
              <CardContent className="p-5 space-y-2">
                <div className="flex items-center justify-between text-xs text-ink-muted">
                  <span>Tiền cọc đang giữ của khách</span>
                  <CalendarClock className="w-4 h-4 text-status-warning" />
                </div>
                <strong className="font-mono text-2xl font-bold text-status-warning-text block tabular-nums">
                  {formatVnd(summary.heldDeposits)}
                </strong>
                <span className="text-[11px] text-ink-muted block">
                  Sẽ hoàn lại khi tất toán đơn IN_PROGRESS
                </span>
              </CardContent>
            </Card>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
            <Card className="lg:col-span-5">
              <CardContent className="p-5 sm:p-6 space-y-4">
                <h2 className="text-sm font-semibold text-ink">Chi tiết nguồn thu cho thuê</h2>
                <MoneySummaryList
                  items={[
                    { id: 'r-col', label: 'Tiền thuê đã thu (đã trừ hoàn hủy)', amount: summary.rentalCollected },
                    { id: 'late', label: 'Phí trả đồ trễ hạn', amount: summary.lateFeeRevenue, tone: 'muted' },
                    { id: 'dmg', label: 'Phí bồi thường hư hỏng', amount: summary.damageFeeRevenue, tone: 'muted' },
                    {
                      id: 'r-tot',
                      label: 'Cộng doanh thu cho thuê',
                      amount: summary.rentalRevenue,
                      tone: 'primary',
                      isTotal: true,
                      isDividerBefore: true,
                    },
                  ]}
                />

                <div className="pt-3 border-t border-border-default flex flex-wrap gap-2">
                  <Link to={`/dashboard/${shop.slug}/orders?status=PENDING_PAYMENT`}>
                    <Button variant="outline" size="sm" rightIcon={<ArrowRight className="w-3.5 h-3.5" />}>
                      {summary.pendingRentalOrders} đơn thuê chờ cọc 30%
                    </Button>
                  </Link>
                  <Link to={`/dashboard/${shop.slug}/orders?tab=sales`}>
                    <Button variant="outline" size="sm" rightIcon={<ArrowRight className="w-3.5 h-3.5" />}>
                      {summary.pendingSaleOrders} đơn mua chờ xác nhận
                    </Button>
                  </Link>
                </div>
              </CardContent>
            </Card>

            <Card className="lg:col-span-7">
              <CardContent className="p-5 sm:p-6 space-y-5">
                <h2 className="text-sm font-semibold text-ink">Vận hành giao / trả & thử đồ hôm nay</h2>

                <div className="space-y-2">
                  <div className="flex items-center justify-between text-xs font-semibold text-ink">
                    <span>Cần giao / thu đủ tiền hôm nay ({summary.todayPickups.length})</span>
                    <span>Trả đồ cần tất toán hôm nay ({summary.todayReturns.length})</span>
                  </div>

                  {summary.todayPickups.length === 0 && summary.todayReturns.length === 0 ? (
                    <p className="text-xs text-ink-muted py-3">
                      Không có đơn thuê cần giao hoặc trả trong hôm nay.
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {summary.todayPickups.map((t) => (
                        <Link
                          key={t.orderId}
                          to={`/dashboard/${shop.slug}/orders?orderId=${t.orderId}`}
                          className="flex items-center justify-between p-2.5 rounded-lg border border-border-default hover:bg-surface-subtle text-xs"
                        >
                          <div>
                            <span className="font-mono font-semibold text-primary mr-2">
                              {t.publicCode}
                            </span>
                            <span className="font-medium text-ink">{t.customerName}</span>
                          </div>
                          <Badge tone="info" size="sm">
                            Giao {formatDateTimeVi(t.pickupAt)}
                          </Badge>
                        </Link>
                      ))}
                      {summary.todayReturns.map((t) => (
                        <Link
                          key={t.orderId}
                          to={`/dashboard/${shop.slug}/orders?orderId=${t.orderId}`}
                          className="flex items-center justify-between p-2.5 rounded-lg border border-border-default hover:bg-surface-subtle text-xs"
                        >
                          <div>
                            <span className="font-mono font-semibold text-primary mr-2">
                              {t.publicCode}
                            </span>
                            <span className="font-medium text-ink">{t.customerName}</span>
                          </div>
                          <Badge tone="warning" size="sm">
                            Trả {formatDateTimeVi(t.returnDueAt)}
                          </Badge>
                        </Link>
                      ))}
                    </div>
                  )}
                </div>

                {summary.todayFittings.length > 0 && (
                  <div className="space-y-2 pt-2 border-t border-border-default">
                    <span className="text-xs font-semibold text-ink block">
                      Lịch hẹn thử đồ hôm nay ({summary.todayFittings.length})
                    </span>
                    <div className="space-y-1.5">
                      {summary.todayFittings.map((f) => (
                        <Link
                          key={f.appointmentId}
                          to={`/dashboard/${shop.slug}/schedule?tab=fittings`}
                          className="flex items-center justify-between p-2 rounded-lg bg-surface-subtle text-xs"
                        >
                          <span className="font-medium text-ink">
                            {formatTimeVi(f.startsAt)} · {f.customerName} ({f.customerPhone || '—'})
                          </span>
                          <Badge tone="neutral" size="sm">
                            {f.status}
                          </Badge>
                        </Link>
                      ))}
                    </div>
                  </div>
                )}
              </CardContent>
            </Card>
          </div>
        </>
      )}
    </div>
  );
};
