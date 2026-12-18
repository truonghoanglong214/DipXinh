import { Link } from 'react-router-dom';
import { AlertTriangle, ArrowRight, ShieldCheck } from 'lucide-react';
import type { ShopAnalyticsDto } from '@/domains/reporting';
import { Badge, Card, CardContent } from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

export interface DepositRiskPanelProps {
  shopSlug: string;
  orders: ShopAnalyticsDto['depositRiskOrders'];
}

export function DepositRiskPanel({ shopSlug, orders }: DepositRiskPanelProps) {
  return (
    <Card className="h-full border-border-default bg-surface">
      <CardContent className="flex h-full flex-col gap-4 p-5">
        <div className="flex items-start justify-between gap-3">
          <div>
            <h2 className="text-sm font-semibold text-ink">
              Đơn đang giữ cọc thế chân
            </h2>
            <p className="mt-0.5 text-xs text-ink-muted">
              Theo dõi các đơn đang thuê (`IN_PROGRESS`), ưu tiên đơn quá hạn trả đồ.
            </p>
          </div>
          <Badge tone="warning" className="shrink-0 font-mono tabular-nums">
            {orders.length} đơn
          </Badge>
        </div>

        {orders.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center rounded-xl border border-dashed border-border-default bg-surface-subtle/50 px-4 py-8 text-center">
            <ShieldCheck className="h-7 w-7 text-status-success" aria-hidden="true" />
            <p className="mt-2 text-sm font-medium text-ink">
              Không có đơn nào đang giữ cọc thế chân
            </p>
            <p className="mt-0.5 text-xs text-ink-subtle">
              Tất cả tiền cọc đã được tất toán hoặc chưa phát sinh giao đồ mới.
            </p>
          </div>
        ) : (
          <div className="divide-y divide-border-subtle">
            {orders.map((order) => (
              <div
                key={order.orderId}
                className="flex flex-wrap items-center justify-between gap-3 py-3 first:pt-0 last:pb-0"
              >
                <div className="min-w-0 space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <Link
                      to={`/dashboard/${encodeURIComponent(shopSlug)}/orders?orderId=${encodeURIComponent(order.orderId)}`}
                      className="inline-flex items-center gap-1 font-mono text-xs font-semibold text-primary hover:underline"
                    >
                      {order.publicCode}
                      <ArrowRight className="h-3 w-3" aria-hidden="true" />
                    </Link>
                    {order.isOverdue ? (
                      <Badge tone="danger" className="gap-1">
                        <AlertTriangle className="h-3 w-3" aria-hidden="true" />
                        Quá hạn trả
                      </Badge>
                    ) : (
                      <Badge tone="info">Đang thuê</Badge>
                    )}
                  </div>
                  <p className="truncate text-xs text-ink">
                    {order.customerName}
                    {order.customerPhone ? (
                      <span className="ml-1.5 font-mono text-ink-subtle">
                        · {order.customerPhone}
                      </span>
                    ) : null}
                  </p>
                  <p className="text-[11px] text-ink-subtle">
                    Hạn trả: <span className="font-mono">{formatDateTimeVi(order.returnDueAt)}</span>
                  </p>
                </div>

                <div className="text-right">
                  <p className="text-[11px] uppercase tracking-wide text-ink-subtle">
                    Cọc đang giữ
                  </p>
                  <p className="font-mono text-sm font-semibold tabular-nums text-status-warning-text">
                    {formatVnd(order.depositHeld)}
                  </p>
                </div>
              </div>
            ))}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
