import React from 'react';
import { cn } from '@/shared/utils';

export type BadgeTone = 'primary' | 'success' | 'warning' | 'danger' | 'info' | 'neutral';
export type BadgeStyle = 'soft' | 'solid' | 'outline';
export type BadgeSize = 'sm' | 'md';

export interface BadgeProps extends React.HTMLAttributes<HTMLSpanElement> {
  tone?: BadgeTone;
  styleVariant?: BadgeStyle;
  size?: BadgeSize;
  withDot?: boolean;
}

export const Badge: React.FC<BadgeProps> = ({
  children,
  tone = 'neutral',
  styleVariant = 'soft',
  size = 'md',
  withDot = false,
  className,
  ...props
}) => {
  const sizeClasses = {
    sm: 'text-[11px] px-2 py-0.5 gap-1 font-medium',
    md: 'text-xs px-2.5 py-0.5 gap-1.5 font-medium',
  };

  const toneClasses: Record<BadgeTone, Record<BadgeStyle, { root: string; dot: string }>> = {
    primary: {
      soft: {
        root: 'bg-primary-soft text-primary border border-primary-border',
        dot: 'bg-primary',
      },
      solid: {
        root: 'bg-primary text-primary-foreground border border-transparent',
        dot: 'bg-primary-foreground',
      },
      outline: {
        root: 'border border-primary text-primary bg-transparent',
        dot: 'bg-primary',
      },
    },
    success: {
      soft: {
        root: 'bg-status-success-soft text-status-success-text border border-status-success-border',
        dot: 'bg-status-success',
      },
      solid: {
        root: 'bg-status-success text-white border border-transparent',
        dot: 'bg-white',
      },
      outline: {
        root: 'border border-status-success text-status-success-text bg-transparent',
        dot: 'bg-status-success',
      },
    },
    warning: {
      soft: {
        root: 'bg-status-warning-soft text-status-warning-text border border-status-warning-border',
        dot: 'bg-status-warning',
      },
      solid: {
        root: 'bg-status-warning text-white border border-transparent',
        dot: 'bg-white',
      },
      outline: {
        root: 'border border-status-warning text-status-warning-text bg-transparent',
        dot: 'bg-status-warning',
      },
    },
    danger: {
      soft: {
        root: 'bg-status-danger-soft text-status-danger-text border border-status-danger-border',
        dot: 'bg-status-danger',
      },
      solid: {
        root: 'bg-status-danger text-white border border-transparent',
        dot: 'bg-white',
      },
      outline: {
        root: 'border border-status-danger text-status-danger-text bg-transparent',
        dot: 'bg-status-danger',
      },
    },
    info: {
      soft: {
        root: 'bg-status-info-soft text-status-info-text border border-status-info-border',
        dot: 'bg-status-info',
      },
      solid: {
        root: 'bg-status-info text-white border border-transparent',
        dot: 'bg-white',
      },
      outline: {
        root: 'border border-status-info text-status-info-text bg-transparent',
        dot: 'bg-status-info',
      },
    },
    neutral: {
      soft: {
        root: 'bg-status-neutral-soft text-status-neutral-text border border-status-neutral-border',
        dot: 'bg-status-neutral',
      },
      solid: {
        root: 'bg-status-neutral text-white border border-transparent',
        dot: 'bg-white',
      },
      outline: {
        root: 'border border-border-strong text-status-neutral-text bg-transparent',
        dot: 'bg-status-neutral',
      },
    },
  };

  const selectedTone = toneClasses[tone][styleVariant];

  return (
    <span
      className={cn(
        'inline-flex items-center rounded-full tracking-normal select-none whitespace-nowrap',
        sizeClasses[size],
        selectedTone.root,
        className
      )}
      {...props}
    >
      {withDot && (
        <span
          className={cn('w-1.5 h-1.5 rounded-full shrink-0', selectedTone.dot)}
          aria-hidden="true"
        />
      )}
      <span>{children}</span>
    </span>
  );
};
