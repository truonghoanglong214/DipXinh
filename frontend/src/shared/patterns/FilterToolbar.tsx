import React from 'react';
import { RotateCcw, Search, X } from 'lucide-react';
import { Button, Input } from '@/shared/ui';
import { cn } from '@/shared/utils';

export interface FilterChipOption {
  id: string;
  label: string;
  count?: number;
}

export interface FilterToolbarProps {
  searchValue?: string;
  onSearchChange?: (value: string) => void;
  searchPlaceholder?: string;
  filters?: FilterChipOption[];
  activeFilterId?: string;
  onFilterChange?: (id: string) => void;
  extraControls?: React.ReactNode;
  hasActiveFilters?: boolean;
  onReset?: () => void;
  className?: string;
}

/**
 * Reusable search + filter chip bar + secondary controls + reset action.
 */
export const FilterToolbar: React.FC<FilterToolbarProps> = ({
  searchValue = '',
  onSearchChange,
  searchPlaceholder = 'Tìm kiếm...',
  filters,
  activeFilterId,
  onFilterChange,
  extraControls,
  hasActiveFilters = false,
  onReset,
  className,
}) => {
  return (
    <div className={cn('space-y-3', className)}>
      {(onSearchChange || extraControls || (hasActiveFilters && onReset)) && (
        <div className="flex flex-wrap items-center justify-between gap-2.5">
          {onSearchChange && (
            <div className="relative w-full sm:flex-1 sm:min-w-[220px] sm:max-w-sm">
              <Input
                sizeVariant="sm"
                value={searchValue}
                onChange={(e) => onSearchChange(e.target.value)}
                placeholder={searchPlaceholder}
                leftIcon={<Search className="w-3.5 h-3.5" />}
                className={searchValue ? 'pr-8' : undefined}
              />
              {searchValue && (
                <button
                  type="button"
                  onClick={() => onSearchChange('')}
                  aria-label="Xóa từ khóa tìm kiếm"
                  className="absolute right-2 top-1/2 -translate-y-1/2 p-1 text-ink-subtle hover:text-ink rounded cursor-pointer"
                >
                  <X className="w-3.5 h-3.5" />
                </button>
              )}
            </div>
          )}

          <div className="flex flex-wrap items-center gap-2">
            {extraControls}
            {hasActiveFilters && onReset && (
              <Button
                variant="ghost"
                size="sm"
                leftIcon={<RotateCcw className="w-3.5 h-3.5" />}
                onClick={onReset}
              >
                Xóa lọc
              </Button>
            )}
          </div>
        </div>
      )}

      {filters && filters.length > 0 && onFilterChange && (
        <div
          role="group"
          aria-label="Lọc theo trạng thái"
          className="flex items-center gap-1.5 overflow-x-auto no-scrollbar pb-0.5"
        >
          {filters.map((chip) => {
            const isActive = chip.id === activeFilterId;
            return (
              <button
                key={chip.id}
                type="button"
                aria-pressed={isActive}
                onClick={() => onFilterChange(chip.id)}
                className={cn(
                  'inline-flex items-center gap-1.5 h-8 px-3 rounded-full text-xs font-medium whitespace-nowrap border transition-colors cursor-pointer shrink-0',
                  'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-ring',
                  isActive
                    ? 'bg-primary text-primary-foreground border-primary'
                    : 'bg-surface text-ink-muted border-border-default hover:text-ink hover:bg-surface-subtle'
                )}
              >
                <span>{chip.label}</span>
                {chip.count !== undefined && (
                  <span
                    className={cn(
                      'inline-flex items-center justify-center min-w-4.5 h-4.5 px-1 rounded-full text-[10px] font-mono tabular-nums',
                      isActive
                        ? 'bg-primary-foreground/20 text-primary-foreground'
                        : 'bg-surface-subtle text-ink-muted'
                    )}
                  >
                    {chip.count}
                  </span>
                )}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
};
