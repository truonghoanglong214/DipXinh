import React from 'react';
import { cn, formatVnd, parseVndInput } from '@/shared/utils';

export interface MoneyInputProps
  extends Omit<
    React.InputHTMLAttributes<HTMLInputElement>,
    'type' | 'value' | 'onChange' | 'size'
  > {
  value: number;
  onChange: (value: number) => void;
  min?: number;
  max?: number;
  sizeVariant?: 'sm' | 'md' | 'lg';
  isError?: boolean;
  currencySymbol?: string;
}

/**
 * VND integer money input with automatic thousand-separator formatting (`1.250.000 ₫`)
 * and numeric-only mobile keypad.
 */
export const MoneyInput = React.forwardRef<HTMLInputElement, MoneyInputProps>(
  (
    {
      value,
      onChange,
      min = 0,
      max,
      sizeVariant = 'md',
      isError = false,
      currencySymbol = '₫',
      disabled,
      className,
      placeholder = '0',
      onBlur,
      ...props
    },
    ref
  ) => {
    const sizeClasses = {
      sm: 'h-8 pl-2.5 pr-8 text-xs rounded-md',
      md: 'h-10 pl-3.5 pr-9 text-sm rounded-lg',
      lg: 'h-11 pl-4 pr-10 text-base rounded-lg',
    };

    const displayValue =
      typeof value === 'number' && Number.isFinite(value) && value > 0
        ? formatVnd(value, { showSymbol: false })
        : value === 0
          ? ''
          : '';

    const handleChange = (event: React.ChangeEvent<HTMLInputElement>) => {
      const parsed = parseVndInput(event.target.value);
      if (max !== undefined && parsed > max) {
        onChange(max);
        return;
      }
      onChange(parsed);
    };

    const handleBlur = (event: React.FocusEvent<HTMLInputElement>) => {
      let clamped = value;
      if (clamped < min) clamped = min;
      if (max !== undefined && clamped > max) clamped = max;
      if (clamped !== value) {
        onChange(clamped);
      }
      onBlur?.(event);
    };

    return (
      <div className="relative flex items-center w-full">
        <input
          ref={ref}
          type="text"
          inputMode="numeric"
          autoComplete="off"
          disabled={disabled}
          aria-invalid={isError ? 'true' : undefined}
          value={displayValue}
          placeholder={placeholder}
          onChange={handleChange}
          onBlur={handleBlur}
          className={cn(
            'w-full bg-surface text-ink border font-mono tabular-nums text-right transition-colors duration-150',
            'placeholder:text-ink-placeholder',
            'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-offset-1 focus-visible:ring-ring',
            isError
              ? 'border-status-danger focus-visible:ring-status-danger'
              : 'border-border-default hover:border-border-strong focus-visible:border-primary',
            disabled && 'bg-surface-subtle text-ink-muted cursor-not-allowed opacity-60',
            sizeClasses[sizeVariant],
            className
          )}
          {...props}
        />
        <span
          aria-hidden="true"
          className="absolute right-3 text-xs font-medium text-ink-muted pointer-events-none select-none"
        >
          {currencySymbol}
        </span>
      </div>
    );
  }
);

MoneyInput.displayName = 'MoneyInput';
