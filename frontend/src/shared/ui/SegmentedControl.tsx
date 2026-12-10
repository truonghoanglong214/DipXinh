import React from 'react';
import { cn } from '@/shared/utils';

export interface SegmentedOption<T extends string = string> {
  value: T;
  label: string;
  count?: number;
  icon?: React.ReactNode;
  disabled?: boolean;
}

export interface SegmentedControlProps<T extends string = string> {
  options: SegmentedOption<T>[];
  value: T;
  onChange: (value: T) => void;
  size?: 'sm' | 'md';
  fullWidth?: boolean;
  ariaLabel?: string;
  className?: string;
}

/**
 * Compact mode switcher (e.g. `Thuê` vs `Mua`, `Đơn thuê` / `Trạm QR` / `Đơn bán`).
 */
export function SegmentedControl<T extends string = string>({
  options,
  value,
  onChange,
  size = 'md',
  fullWidth = false,
  ariaLabel = 'Chọn chế độ',
  className,
}: SegmentedControlProps<T>) {
  const sizeClass = size === 'sm' ? 'h-8 px-2.5 text-xs' : 'h-9 px-3.5 text-xs sm:text-sm';

  return (
    <div
      role="radiogroup"
      aria-label={ariaLabel}
      className={cn(
        'inline-flex items-center p-1 rounded-lg bg-surface-subtle border border-border-default gap-1',
        fullWidth && 'w-full',
        className
      )}
    >
      {options.map((opt) => {
        const isSelected = opt.value === value;
        return (
          <button
            key={opt.value}
            type="button"
            role="radio"
            aria-checked={isSelected}
            disabled={opt.disabled}
            onClick={() => onChange(opt.value)}
            className={cn(
              'inline-flex items-center justify-center gap-1.5 rounded-md font-medium whitespace-nowrap transition-all duration-150',
              'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring',
              fullWidth && 'flex-1',
              sizeClass,
              isSelected
                ? 'bg-surface text-ink shadow-card font-semibold border border-border-subtle'
                : 'text-ink-muted hover:text-ink border border-transparent',
              opt.disabled ? 'opacity-40 cursor-not-allowed' : 'cursor-pointer'
            )}
          >
            {opt.icon && <span className="shrink-0">{opt.icon}</span>}
            <span>{opt.label}</span>
            {opt.count !== undefined && (
              <span
                className={cn(
                  'px-1.5 py-0.2 rounded-full text-[10px] font-mono tabular-nums',
                  isSelected
                    ? 'bg-primary-soft text-primary'
                    : 'bg-surface text-ink-muted'
                )}
              >
                {opt.count}
              </span>
            )}
          </button>
        );
      })}
    </div>
  );
}
