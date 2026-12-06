import React, { useId } from 'react';
import { Check, Minus } from 'lucide-react';
import { cn } from '@/shared/utils';

export interface CheckboxProps
  extends Omit<React.InputHTMLAttributes<HTMLInputElement>, 'type' | 'onChange'> {
  checked?: boolean;
  indeterminate?: boolean;
  onChange?: (checked: boolean, event: React.ChangeEvent<HTMLInputElement>) => void;
  label?: React.ReactNode;
  description?: React.ReactNode;
}

export const Checkbox = React.forwardRef<HTMLInputElement, CheckboxProps>(
  (
    {
      id,
      checked = false,
      indeterminate = false,
      onChange,
      label,
      description,
      disabled,
      className,
      ...props
    },
    ref
  ) => {
    const generatedId = useId();
    const inputId = id || generatedId;

    return (
      <label
        htmlFor={inputId}
        className={cn(
          'inline-flex items-start gap-2.5 select-none',
          disabled ? 'cursor-not-allowed opacity-55' : 'cursor-pointer',
          className
        )}
      >
        <span className="relative flex items-center justify-center mt-0.5 shrink-0">
          <input
            ref={(node) => {
              if (node) {
                node.indeterminate = indeterminate;
              }
              if (typeof ref === 'function') {
                ref(node);
              } else if (ref) {
                (ref as React.MutableRefObject<HTMLInputElement | null>).current = node;
              }
            }}
            id={inputId}
            type="checkbox"
            checked={checked}
            disabled={disabled}
            onChange={(e) => onChange?.(e.target.checked, e)}
            className="peer sr-only"
            {...props}
          />
          <span
            aria-hidden="true"
            className={cn(
              'w-4.5 h-4.5 rounded-[5px] border flex items-center justify-center transition-colors duration-150',
              'peer-focus-visible:ring-2 peer-focus-visible:ring-ring peer-focus-visible:ring-offset-1',
              checked || indeterminate
                ? 'bg-primary border-primary text-primary-foreground'
                : 'bg-surface border-border-strong hover:border-primary'
            )}
          >
            {indeterminate ? (
              <Minus className="w-3 h-3 stroke-[2.5]" />
            ) : checked ? (
              <Check className="w-3 h-3 stroke-[2.5]" />
            ) : null}
          </span>
        </span>
        {(label || description) && (
          <span className="min-w-0 leading-snug">
            {label && <span className="block text-sm font-medium text-ink">{label}</span>}
            {description && (
              <span className="block text-xs text-ink-muted mt-0.5 leading-relaxed">
                {description}
              </span>
            )}
          </span>
        )}
      </label>
    );
  }
);

Checkbox.displayName = 'Checkbox';
