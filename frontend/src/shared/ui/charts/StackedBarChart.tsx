import { useState } from 'react';
import { formatCompactVnd, formatVnd } from '@/shared/utils/currency';
import { cn } from '@/shared/utils/cn';

export interface StackedBarSeries {
  key: string;
  label: string;
  color: string;
}

export interface StackedBarDatum {
  label: string;
  values: Record<string, number>;
  meta?: string;
}

export interface StackedBarChartProps {
  data: StackedBarDatum[];
  series: StackedBarSeries[];
  formatValue?: (val: number) => string;
  formatTick?: (val: number) => string;
  height?: number;
  emptyText?: string;
  className?: string;
}

export function StackedBarChart({
  data,
  series,
  formatValue = (v) => formatVnd(v),
  formatTick = (v) => formatCompactVnd(v),
  height = 260,
  emptyText = 'Chưa có dữ liệu phát sinh trong khoảng thời gian này.',
  className,
}: StackedBarChartProps) {
  const [hoveredIdx, setHoveredIdx] = useState<number | null>(null);

  const totals = data.map((d) =>
    series.reduce((sum, s) => sum + Math.max(0, d.values[s.key] ?? 0), 0)
  );
  const maxVal = Math.max(0, ...totals);

  if (data.length === 0 || maxVal === 0) {
    return (
      <div
        className={cn(
          'flex flex-col items-center justify-center rounded-xl border border-dashed border-border-default bg-surface-subtle/50 px-4 text-center text-sm text-ink-subtle',
          className
        )}
        style={{ height }}
      >
        {emptyText}
      </div>
    );
  }

  const svgWidth = 680;
  const svgHeight = height;
  const padLeft = 56;
  const padRight = 14;
  const padTop = 14;
  const padBottom = 30;
  const plotW = svgWidth - padLeft - padRight;
  const plotH = svgHeight - padTop - padBottom;

  const yTicks = [0, 0.25, 0.5, 0.75, 1];
  const barSlotW = plotW / data.length;
  const barW = Math.max(6, Math.min(34, barSlotW * 0.62));
  const labelEvery = data.length > 18 ? Math.ceil(data.length / 8) : data.length > 10 ? 2 : 1;

  const activeDatum = hoveredIdx !== null ? data[hoveredIdx] : null;
  const activeTotal = hoveredIdx !== null ? totals[hoveredIdx] : 0;

  return (
    <div className={cn('relative flex flex-col gap-3', className)}>
      {/* Legend + Active Tooltip Strip */}
      <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
        <div className="flex flex-wrap items-center gap-4">
          {series.map((s) => (
            <div key={s.key} className="flex items-center gap-1.5 text-ink-muted">
              <span
                className="h-2.5 w-2.5 rounded-sm"
                style={{ backgroundColor: s.color }}
                aria-hidden="true"
              />
              <span>{s.label}</span>
            </div>
          ))}
        </div>

        {activeDatum ? (
          <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border-default bg-surface-subtle px-2.5 py-1 font-mono text-[11px] tabular-nums text-ink">
            <span className="font-sans font-semibold">{activeDatum.label}</span>
            {series.map((s) => (
              <span key={s.key} className="text-ink-muted">
                {s.label}: <strong className="text-ink">{formatValue(activeDatum.values[s.key] ?? 0)}</strong>
              </span>
            ))}
            <span className="text-primary">
              Tổng: <strong>{formatValue(activeTotal)}</strong>
            </span>
          </div>
        ) : (
          <span className="text-[11px] text-ink-subtle">Di chuột vào cột để xem chi tiết</span>
        )}
      </div>

      <div className="w-full overflow-hidden">
        <svg
          viewBox={`0 0 ${svgWidth} ${svgHeight}`}
          className="h-auto w-full select-none"
          role="img"
          aria-label="Biểu đồ cột xếp chồng theo thời gian"
          onMouseLeave={() => setHoveredIdx(null)}
        >
          {/* Horizontal gridlines & Y ticks */}
          {yTicks.map((ratio) => {
            const tickVal = maxVal * ratio;
            const y = padTop + plotH * (1 - ratio);
            return (
              <g key={ratio}>
                <line
                  x1={padLeft}
                  y1={y}
                  x2={svgWidth - padRight}
                  y2={y}
                  stroke="var(--color-border-subtle)"
                  strokeDasharray={ratio === 0 ? undefined : '3 3'}
                  strokeWidth={1}
                />
                <text
                  x={padLeft - 8}
                  y={y + 3.5}
                  textAnchor="end"
                  className="fill-ink-subtle font-mono text-[10px]"
                >
                  {ratio === 0 ? '0' : formatTick(tickVal)}
                </text>
              </g>
            );
          })}

          {/* Bars */}
          {data.map((d, idx) => {
            const xCenter = padLeft + barSlotW * idx + barSlotW / 2;
            const x = xCenter - barW / 2;
            const isHovered = hoveredIdx === idx;
            let currentY = padTop + plotH;

            return (
              <g
                key={`${d.label}-${idx}`}
                tabIndex={0}
                onMouseEnter={() => setHoveredIdx(idx)}
                onFocus={() => setHoveredIdx(idx)}
                className="cursor-pointer outline-none"
              >
                {/* Hover highlight column */}
                <rect
                  x={padLeft + barSlotW * idx}
                  y={padTop}
                  width={barSlotW}
                  height={plotH}
                  fill={isHovered ? 'var(--color-surface-subtle)' : 'transparent'}
                  rx={4}
                />

                {series.map((s) => {
                  const val = Math.max(0, d.values[s.key] ?? 0);
                  const segH = maxVal > 0 ? (val / maxVal) * plotH : 0;
                  currentY -= segH;
                  if (segH <= 0) return null;
                  return (
                    <rect
                      key={s.key}
                      x={x}
                      y={currentY}
                      width={barW}
                      height={Math.max(1.5, segH)}
                      fill={s.color}
                      opacity={hoveredIdx === null || isHovered ? 1 : 0.45}
                      rx={2}
                    />
                  );
                })}

                {(() => {
                  const isLast = idx === data.length - 1;
                  const tooCloseToLast =
                    labelEvery > 1 &&
                    !isLast &&
                    data.length - 1 - idx < Math.ceil(labelEvery * 0.6);
                  const shouldShowLabel = isLast || (idx % labelEvery === 0 && !tooCloseToLast);
                  if (!shouldShowLabel) return null;
                  return (
                    <text
                      x={xCenter}
                      y={svgHeight - 8}
                      textAnchor="middle"
                      className="fill-ink-subtle font-mono text-[10px]"
                    >
                      {d.label}
                    </text>
                  );
                })()}
              </g>
            );
          })}
        </svg>
      </div>
    </div>
  );
}
