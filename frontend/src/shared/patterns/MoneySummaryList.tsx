import React from 'react';
import { cn, formatVnd } from '@/shared/utils';

export type MoneySummaryTone = 'default' | 'muted' | 'primary' | 'success' | 'warning' | 'danger';

export interface MoneySummaryItem {
  id: string;
  label: React.ReactNode;
  amount: number;
  helperText?: React.ReactNode;
  tone?: MoneySummaryTone;
  /** Optional sign prefix such as `"-"` or `"+"`. */
  prefix?: '+' | '-' | '';
  isTotal?: boolean;
  isDividerBefore?: boolean;
}

export interface MoneySummaryListProps {
  items: MoneySummaryItem[];
  title?: React.ReactNode;
  className?: string;
}

const TONE_AMOUNT_CLASS: Record<MoneySummaryTone, string> = {
  default: 'text-ink',
  muted: 'text-ink-muted',
  primary: 'text-primary',
  success: 'text-status-success-text',
  warning: 'text-status-warning-text',
  danger: 'text-status-danger-text',
};

/**
 * Right-aligned tabular-nums financial breakdown list for rental quotes,
 * deposit ledgers (5A), and checkout summaries.
 */
export const MoneySummaryList: React.FC<MoneySummaryListProps> = ({
  items,
  title,
  className,
}) => {
  return (
    <div
      className={cn(
        'rounded-xl border border-border-default bg-surface p-4 space-y-2.5',
        className
      )}
    >
      {title && (
        <div className="text-xs font-semibold uppercase tracking-[0.06em] text-ink-muted pb-1 border-b border-border-subtle">
          {title}
        </div>
      )}
      <dl className="space-y-2">
        {items.map((item) => {
          const tone = item.tone ?? 'default';
          const formatted = formatVnd(Math.abs(item.amount));
          const displayPrefix =
            item.prefix !== undefined ? item.prefix : item.amount < 0 ? '-' : '';

          return (
            <React.Fragment key={item.id}>
              {item.isDividerBefore && <div className="border-t border-border-default my-2" />}
              <div
                className={cn(
                  'flex items-start justify-between gap-4',
                  item.isTotal && 'pt-2 border-t border-border-default'
                )}
              >
                <dt className="min-w-0">
                  <span
                    className={cn(
                      'block leading-snug',
                      item.isTotal
                        ? 'text-sm font-semibold text-ink'
                        : 'text-xs font-medium text-ink-muted'
                    )}
                  >
                    {item.label}
                  </span>
                  {item.helperText && (
                    <span className="block text-[11px] text-ink-subtle mt-0.5 leading-normal">
                      {item.helperText}
                    </span>
                  )}
                </dt>
                <dd
                  className={cn(
                    'font-mono tabular-nums whitespace-nowrap shrink-0 text-right',
                    item.isTotal ? 'text-base font-semibold' : 'text-xs font-semibold',
                    TONE_AMOUNT_CLASS[tone]
                  )}
                >
                  {displayPrefix ? `${displayPrefix} ${formatted}` : formatted}
                </dd>
              </div>
            </React.Fragment>
          );
        })}
      </dl>
    </div>
  );
};
