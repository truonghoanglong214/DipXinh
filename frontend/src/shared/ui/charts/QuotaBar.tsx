import { cn } from '@/shared/utils/cn';

export interface QuotaBarProps {
  label: string;
  used: number;
  limit: number;
  unit?: string;
  className?: string;
}

export function QuotaBar({ label, used, limit, unit, className }: QuotaBarProps) {
  const safeLimit = limit > 0 ? limit : 0;
  const pct = safeLimit > 0 ? Math.min(100, Math.round((used / safeLimit) * 100)) : 0;
  const isDanger = pct >= 95;
  const isWarning = !isDanger && pct >= 80;

  return (
    <div className={cn('space-y-1.5', className)}>
      <div className="flex items-center justify-between gap-2 text-xs">
        <span className="font-medium text-ink-muted">{label}</span>
        <span className="font-mono tabular-nums text-ink">
          {used} / {limit > 0 ? limit : '∞'}
          {unit ? ` ${unit}` : ''}{' '}
          {limit > 0 ? (
            <span
              className={cn(
                'ml-1 text-[11px]',
                isDanger
                  ? 'font-semibold text-status-danger-text'
                  : isWarning
                    ? 'font-semibold text-status-warning-text'
                    : 'text-ink-subtle'
              )}
            >
              ({pct}%)
            </span>
          ) : null}
        </span>
      </div>
      <div className="h-2 w-full overflow-hidden rounded-full bg-surface-subtle">
        <div
          className={cn(
            'h-full rounded-full transition-all',
            isDanger
              ? 'bg-status-danger'
              : isWarning
                ? 'bg-status-warning'
                : 'bg-primary'
          )}
          style={{ width: `${pct}%` }}
        />
      </div>
    </div>
  );
}
