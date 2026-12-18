import { SegmentedControl } from '@/shared/ui/SegmentedControl';
import { cn } from '@/shared/utils/cn';

export type ChartGranularity = 'DAY' | 'WEEK' | 'MONTH';

export interface DateRangeValue {
  from: string;
  to: string;
  granularity: ChartGranularity;
}

export interface DateRangePresetsProps {
  from: string;
  to: string;
  granularity?: ChartGranularity;
  showGranularity?: boolean;
  onChange: (next: DateRangeValue) => void;
  className?: string;
}

function toIsoDate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function shiftDays(base: Date, delta: number): string {
  const copy = new Date(base);
  copy.setDate(copy.getDate() + delta);
  return toIsoDate(copy);
}

export function DateRangePresets({
  from,
  to,
  granularity = 'DAY',
  showGranularity = true,
  onChange,
  className,
}: DateRangePresetsProps) {
  const today = new Date();
  const todayStr = toIsoDate(today);
  const monthStartStr = toIsoDate(new Date(today.getFullYear(), today.getMonth(), 1));
  const last7Str = shiftDays(today, -6);
  const last30Str = shiftDays(today, -29);

  const presets: Array<{ id: string; label: string; from: string; to: string }> = [
    { id: 'today', label: 'Hôm nay', from: todayStr, to: todayStr },
    { id: '7d', label: '7 ngày', from: last7Str, to: todayStr },
    { id: '30d', label: '30 ngày', from: last30Str, to: todayStr },
    { id: 'month', label: 'Tháng này', from: monthStartStr, to: todayStr },
  ];

  return (
    <div
      className={cn(
        'flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border-default bg-surface px-3.5 py-2.5 shadow-[var(--shadow-card)]',
        className
      )}
    >
      <div className="flex flex-wrap items-center gap-1.5">
        {presets.map((preset) => {
          const active = from === preset.from && to === preset.to;
          return (
            <button
              key={preset.id}
              type="button"
              onClick={() => onChange({ from: preset.from, to: preset.to, granularity })}
              className={cn(
                'rounded-lg px-2.5 py-1.5 text-xs font-medium transition-colors',
                active
                  ? 'bg-primary text-primary-foreground'
                  : 'bg-surface-subtle text-ink-muted hover:bg-surface-hover hover:text-ink'
              )}
            >
              {preset.label}
            </button>
          );
        })}
      </div>

      <div className="flex flex-wrap items-center gap-2.5">
        <div className="flex items-center gap-1.5 text-xs text-ink-muted">
          <label className="sr-only" htmlFor="range-from-input">
            Từ ngày
          </label>
          <input
            id="range-from-input"
            type="date"
            value={from}
            max={to || todayStr}
            onChange={(e) => {
              if (e.target.value) {
                onChange({ from: e.target.value, to, granularity });
              }
            }}
            className="rounded-lg border border-border-default bg-surface px-2.5 py-1.5 font-mono text-xs text-ink focus:border-primary focus:outline-none"
          />
          <span className="text-ink-subtle">→</span>
          <label className="sr-only" htmlFor="range-to-input">
            Đến ngày
          </label>
          <input
            id="range-to-input"
            type="date"
            value={to}
            min={from}
            onChange={(e) => {
              if (e.target.value) {
                onChange({ from, to: e.target.value, granularity });
              }
            }}
            className="rounded-lg border border-border-default bg-surface px-2.5 py-1.5 font-mono text-xs text-ink focus:border-primary focus:outline-none"
          />
        </div>

        {showGranularity ? (
          <SegmentedControl
            size="sm"
            value={granularity}
            onChange={(next) =>
              onChange({ from, to, granularity: next as ChartGranularity })
            }
            options={[
              { value: 'DAY', label: 'Ngày' },
              { value: 'WEEK', label: 'Tuần' },
              { value: 'MONTH', label: 'Tháng' },
            ]}
          />
        ) : null}
      </div>
    </div>
  );
}
