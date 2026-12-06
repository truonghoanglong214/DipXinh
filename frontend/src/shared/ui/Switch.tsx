import React, { useId } from 'react';
import { cn } from '@/shared/utils';

export interface SwitchProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  label?: React.ReactNode;
  description?: React.ReactNode;
  disabled?: boolean;
  size?: 'sm' | 'md';
  id?: string;
  className?: string;
  'aria-label'?: string;
}

export const Switch: React.FC<SwitchProps> = ({
  checked,
  onChange,
  label,
  description,
  disabled = false,
  size = 'md',
  id,
  className,
  'aria-label': ariaLabel,
}) => {
  const generatedId = useId();
  const switchId = id || generatedId;

  const trackSize = size === 'sm' ? 'w-8 h-4.5' : 'w-10 h-5.5';
  const thumbSize = size === 'sm' ? 'w-3.5 h-3.5' : 'w-4.5 h-4.5';
  const thumbTranslate =
    size === 'sm'
      ? checked
        ? 'translate-x-3.5'
        : 'translate-x-0.5'
      : checked
        ? 'translate-x-4.5'
        : 'translate-x-0.5';

  return (
    <div
      className={cn(
        'inline-flex items-start gap-3',
        disabled && 'opacity-55',
        className
      )}
    >
      <button
        id={switchId}
        type="button"
        role="switch"
        aria-checked={checked}
        aria-label={!label ? ariaLabel : undefined}
        disabled={disabled}
        onClick={() => onChange(!checked)}
        className={cn(
          'relative inline-flex items-center shrink-0 rounded-full transition-colors duration-150 mt-0.5',
          'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring focus-visible:ring-offset-2',
          disabled ? 'cursor-not-allowed' : 'cursor-pointer',
          checked ? 'bg-primary' : 'bg-border-strong hover:bg-ink-subtle/60',
          trackSize
        )}
      >
        <span
          aria-hidden="true"
          className={cn(
            'inline-block rounded-full bg-surface shadow-card transition-transform duration-150',
            thumbSize,
            thumbTranslate
          )}
        />
      </button>
      {(label || description) && (
        <label
          htmlFor={switchId}
          className={cn('min-w-0 leading-snug select-none', disabled ? 'cursor-not-allowed' : 'cursor-pointer')}
        >
          {label && <span className="block text-sm font-medium text-ink">{label}</span>}
          {description && (
            <span className="block text-xs text-ink-muted mt-0.5 leading-relaxed">{description}</span>
          )}
        </label>
      )}
    </div>
  );
};
