import React, { useRef } from 'react';
import { cn } from '@/shared/utils';

export interface TabItem {
  id: string;
  label: string;
  count?: number;
  icon?: React.ReactNode;
  disabled?: boolean;
}

export interface TabsProps {
  items: TabItem[];
  activeId: string;
  onChange: (id: string) => void;
  ariaLabel?: string;
  className?: string;
}

/**
 * Horizontal navigation tabs with optional counters and roving keyboard navigation.
 */
export const Tabs: React.FC<TabsProps> = ({
  items,
  activeId,
  onChange,
  ariaLabel = 'Chuyển đổi phân mục',
  className,
}) => {
  const listRef = useRef<HTMLDivElement>(null);

  const handleKeyDown = (event: React.KeyboardEvent<HTMLDivElement>) => {
    const enabled = items.filter((item) => !item.disabled);
    if (enabled.length === 0) return;

    const currentIdx = enabled.findIndex((item) => item.id === activeId);
    let nextItem: TabItem | undefined;

    if (event.key === 'ArrowRight') {
      event.preventDefault();
      nextItem = enabled[(currentIdx + 1) % enabled.length];
    } else if (event.key === 'ArrowLeft') {
      event.preventDefault();
      nextItem = enabled[(currentIdx - 1 + enabled.length) % enabled.length];
    } else if (event.key === 'Home') {
      event.preventDefault();
      nextItem = enabled[0];
    } else if (event.key === 'End') {
      event.preventDefault();
      nextItem = enabled[enabled.length - 1];
    }

    if (nextItem) {
      onChange(nextItem.id);
      const nextBtn = listRef.current?.querySelector<HTMLButtonElement>(
        `[data-tab-id="${nextItem.id}"]`
      );
      nextBtn?.focus();
    }
  };

  return (
    <div
      ref={listRef}
      role="tablist"
      aria-label={ariaLabel}
      onKeyDown={handleKeyDown}
      className={cn(
        'flex items-center gap-1 border-b border-border-default overflow-x-auto no-scrollbar',
        className
      )}
    >
      {items.map((item) => {
        const isActive = item.id === activeId;
        return (
          <button
            key={item.id}
            type="button"
            role="tab"
            data-tab-id={item.id}
            aria-selected={isActive}
            tabIndex={isActive ? 0 : -1}
            disabled={item.disabled}
            onClick={() => onChange(item.id)}
            className={cn(
              'relative inline-flex items-center gap-2 px-3.5 py-2.5 text-xs sm:text-sm font-medium whitespace-nowrap transition-colors shrink-0',
              'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-inset focus-visible:ring-ring rounded-t-md',
              isActive
                ? 'text-primary font-semibold'
                : 'text-ink-muted hover:text-ink',
              item.disabled ? 'opacity-40 cursor-not-allowed' : 'cursor-pointer'
            )}
          >
            {item.icon && <span className="shrink-0">{item.icon}</span>}
            <span>{item.label}</span>
            {item.count !== undefined && (
              <span
                className={cn(
                  'inline-flex items-center justify-center min-w-5 h-5 px-1.5 rounded-full text-[11px] font-mono tabular-nums',
                  isActive
                    ? 'bg-primary-soft text-primary font-semibold'
                    : 'bg-surface-subtle text-ink-muted'
                )}
              >
                {item.count}
              </span>
            )}
            {isActive && (
              <span
                aria-hidden="true"
                className="absolute inset-x-0 bottom-0 h-0.5 bg-primary rounded-full"
              />
            )}
          </button>
        );
      })}
    </div>
  );
};
