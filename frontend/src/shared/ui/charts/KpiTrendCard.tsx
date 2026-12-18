import type { ReactNode } from 'react';
import { TrendingDown, TrendingUp } from 'lucide-react';
import { Card, CardContent } from '@/shared/ui/Card';
import { cn } from '@/shared/utils/cn';

export type KpiTone = 'default' | 'success' | 'warning' | 'danger' | 'info';

export interface KpiTrendCardProps {
  label: string;
  value: string;
  subtext?: string;
  deltaPercent?: number | null;
  icon?: ReactNode;
  tone?: KpiTone;
  className?: string;
}

const TONE_ICON_BG: Record<KpiTone, string> = {
  default: 'bg-primary-soft text-primary border-primary-border',
  success: 'bg-status-success-soft text-status-success border-status-success-border',
  warning: 'bg-status-warning-soft text-status-warning border-status-warning-border',
  danger: 'bg-status-danger-soft text-status-danger border-status-danger-border',
  info: 'bg-status-info-soft text-status-info border-status-info-border',
};

export function KpiTrendCard({
  label,
  value,
  subtext,
  deltaPercent,
  icon,
  tone = 'default',
  className,
}: KpiTrendCardProps) {
  const showDelta = deltaPercent !== undefined;
  const isPositive = typeof deltaPercent === 'number' && deltaPercent > 0;
  const isNegative = typeof deltaPercent === 'number' && deltaPercent < 0;

  return (
    <Card className={cn('h-full border-border-default bg-surface', className)}>
      <CardContent className="flex h-full flex-col justify-between gap-3 p-5">
        <div className="flex items-start justify-between gap-3">
          <div className="min-w-0">
            <p className="text-xs font-medium uppercase tracking-wider text-ink-subtle">
              {label}
            </p>
            <p className="mt-2 truncate font-mono text-2xl font-semibold tabular-nums text-ink">
              {value}
            </p>
          </div>
          {icon ? (
            <div
              className={cn(
                'flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border',
                TONE_ICON_BG[tone]
              )}
              aria-hidden="true"
            >
              {icon}
            </div>
          ) : null}
        </div>

        <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
          {subtext ? (
            <p className="text-xs text-ink-muted">{subtext}</p>
          ) : (
            <span />
          )}

          {showDelta ? (
            deltaPercent === null ? (
              <span className="inline-flex items-center rounded-full border border-status-info-border bg-status-info-soft px-2 py-0.5 text-[11px] font-medium text-status-info-text">
                Mới
              </span>
            ) : (
              <span
                className={cn(
                  'inline-flex items-center gap-1 rounded-full border px-2 py-0.5 font-mono text-[11px] font-medium tabular-nums',
                  isPositive &&
                    'border-status-success-border bg-status-success-soft text-status-success-text',
                  isNegative &&
                    'border-status-danger-border bg-status-danger-soft text-status-danger-text',
                  !isPositive &&
                    !isNegative &&
                    'border-border-default bg-surface-subtle text-ink-muted'
                )}
              >
                {isPositive ? (
                  <TrendingUp className="h-3 w-3" aria-hidden="true" />
                ) : isNegative ? (
                  <TrendingDown className="h-3 w-3" aria-hidden="true" />
                ) : null}
                {isPositive ? '+' : ''}
                {deltaPercent.toFixed(1)}%
              </span>
            )
          ) : null}
        </div>
      </CardContent>
    </Card>
  );
}
