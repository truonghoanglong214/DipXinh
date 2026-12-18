import React from 'react';
import { cn } from '@/shared/utils';

export interface PageHeaderProps {
  title: React.ReactNode;
  subtitle?: React.ReactNode;
  badge?: React.ReactNode;
  backAction?: React.ReactNode;
  actions?: React.ReactNode;
  className?: string;
}

/**
 * Standardized operational page header (clean `font-sans`, no dev task tags).
 */
export const PageHeader: React.FC<PageHeaderProps> = ({
  title,
  subtitle,
  badge,
  backAction,
  actions,
  className,
}) => {
  return (
    <header
      className={cn(
        'flex flex-wrap items-start sm:items-center justify-between gap-3.5 pb-1',
        className
      )}
    >
      <div className="min-w-[240px] flex-1 space-y-1">
        {backAction && <div className="mb-1.5">{backAction}</div>}
        <div className="flex flex-wrap items-center gap-2.5">
          <h1 className="font-sans text-xl sm:text-2xl font-semibold text-ink tracking-tight leading-tight">
            {title}
          </h1>
          {badge}
        </div>
        {subtitle && (
          <p className="text-xs sm:text-sm text-ink-muted leading-relaxed max-w-2xl">
            {subtitle}
          </p>
        )}
      </div>

      {actions && (
        <div className="flex flex-wrap items-center gap-2 max-w-full">{actions}</div>
      )}
    </header>
  );
};
