import { formatVnd } from '@/shared/utils/currency';
import { cn } from '@/shared/utils/cn';

export interface DonutSegment {
  key: string;
  label: string;
  value: number;
  color: string;
}

export interface DonutChartProps {
  segments: DonutSegment[];
  centerLabel?: string;
  centerValue?: string;
  formatValue?: (val: number) => string;
  emptyText?: string;
  className?: string;
}

export function DonutChart({
  segments,
  centerLabel,
  centerValue,
  formatValue = (v) => formatVnd(v),
  emptyText = 'Chưa có dữ liệu phân bổ.',
  className,
}: DonutChartProps) {
  const total = segments.reduce((sum, s) => sum + Math.max(0, s.value), 0);

  if (total === 0) {
    return (
      <div
        className={cn(
          'flex min-h-[140px] items-center justify-center rounded-xl border border-dashed border-border-default bg-surface-subtle/50 px-4 text-center text-xs text-ink-subtle',
          className
        )}
      >
        {emptyText}
      </div>
    );
  }

  const radius = 44;
  const circumference = 2 * Math.PI * radius;
  let offset = 0;

  return (
    <div className={cn('flex flex-col items-center gap-4 sm:flex-row', className)}>
      <div className="relative h-32 w-32 shrink-0">
        <svg viewBox="0 0 120 120" className="h-full w-full -rotate-90" role="img" aria-label="Biểu đồ tỷ trọng">
          <circle
            cx="60"
            cy="60"
            r={radius}
            fill="none"
            stroke="var(--color-surface-subtle)"
            strokeWidth="16"
          />
          {segments.map((seg) => {
            const safeVal = Math.max(0, seg.value);
            if (safeVal === 0) return null;
            const dash = (safeVal / total) * circumference;
            const currentOffset = offset;
            offset += dash;
            return (
              <circle
                key={seg.key}
                cx="60"
                cy="60"
                r={radius}
                fill="none"
                stroke={seg.color}
                strokeWidth="16"
                strokeDasharray={`${dash} ${circumference - dash}`}
                strokeDashoffset={-currentOffset}
              />
            );
          })}
        </svg>

        {(centerLabel || centerValue) && (
          <div className="absolute inset-0 flex flex-col items-center justify-center text-center">
            {centerLabel ? (
              <span className="text-[10px] font-medium uppercase tracking-wide text-ink-subtle">
                {centerLabel}
              </span>
            ) : null}
            {centerValue ? (
              <span className="mt-0.5 font-mono text-xs font-semibold tabular-nums text-ink">
                {centerValue}
              </span>
            ) : null}
          </div>
        )}
      </div>

      <div className="flex w-full flex-1 flex-col gap-2.5">
        {segments.map((seg) => {
          const pct = Math.round((Math.max(0, seg.value) / total) * 100);
          return (
            <div key={seg.key} className="space-y-1">
              <div className="flex items-center justify-between gap-2 text-xs">
                <div className="flex items-center gap-2 text-ink-muted">
                  <span
                    className="h-2.5 w-2.5 shrink-0 rounded-sm"
                    style={{ backgroundColor: seg.color }}
                    aria-hidden="true"
                  />
                  <span className="truncate">{seg.label}</span>
                </div>
                <div className="flex items-center gap-2 font-mono tabular-nums">
                  <span className="font-medium text-ink">{formatValue(seg.value)}</span>
                  <span className="w-9 text-right text-[11px] text-ink-subtle">{pct}%</span>
                </div>
              </div>
              <div className="h-1.5 w-full overflow-hidden rounded-full bg-surface-subtle">
                <div
                  className="h-full rounded-full transition-all"
                  style={{ width: `${pct}%`, backgroundColor: seg.color }}
                />
              </div>
            </div>
          );
        })}
      </div>
    </div>
  );
}
