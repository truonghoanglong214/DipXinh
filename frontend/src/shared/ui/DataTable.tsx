import React from 'react';
import { cn } from '@/shared/utils';
import { EmptyState } from './EmptyState';
import { Pagination, type PaginationProps } from './Pagination';
import { Skeleton } from './Skeleton';

export interface DataTableColumn<T> {
  id: string;
  header: React.ReactNode;
  cell: (row: T) => React.ReactNode;
  align?: 'left' | 'right' | 'center';
  widthClass?: string;
  /** Hides this column in mobile Card-Row mode (< 640px container). */
  hideOnMobile?: boolean;
  /** Label displayed on the left side in mobile Card-Row mode; falls back to `header`. */
  mobileLabel?: React.ReactNode;
  /** Marks this column as the title header of a mobile Card-Row. */
  isMobilePrimary?: boolean;
  /** Marks this column as the top-right action slot of a mobile Card-Row. */
  isMobileAction?: boolean;
}

export interface DataTableProps<T> {
  data: T[];
  columns: DataTableColumn<T>[];
  getRowKey: (row: T) => string;
  onRowClick?: (row: T) => void;
  isLoading?: boolean;
  skeletonRows?: number;
  emptyState?: React.ReactNode;
  emptyTitle?: string;
  emptyDescription?: string;
  stickyHeader?: boolean;
  maxHeightClassName?: string;
  pagination?: PaginationProps;
  className?: string;
}

const ALIGN_MAP = {
  left: 'text-left',
  center: 'text-center',
  right: 'text-right',
} as const;

function isInteractiveTarget(target: EventTarget | null): boolean {
  if (!(target instanceof HTMLElement)) return false;
  return Boolean(
    target.closest('button, a, input, select, textarea, label, [role="menuitem"], [role="button"]')
  );
}

/**
 * Container-responsive DataTable:
 * - Container >= 640px: Sticky-header table with tabular numbers.
 * - Container < 640px (mobile or split view alongside an open Drawer): Automatic Card-Row stack.
 */
export function DataTable<T>({
  data,
  columns,
  getRowKey,
  onRowClick,
  isLoading = false,
  skeletonRows = 5,
  emptyState,
  emptyTitle = 'Chưa có dữ liệu phù hợp',
  emptyDescription = 'Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc để xem các bản ghi khác.',
  stickyHeader = true,
  maxHeightClassName,
  pagination,
  className,
}: DataTableProps<T>) {
  const primaryCol = columns.find((col) => col.isMobilePrimary) ?? columns[0];
  const actionCol = columns.find((col) => col.isMobileAction);
  const mobileDetailCols = columns.filter(
    (col) => !col.hideOnMobile && col.id !== primaryCol?.id && col.id !== actionCol?.id
  );

  const handleRowActivate = (row: T, event: React.MouseEvent<HTMLElement>) => {
    if (!onRowClick || isInteractiveTarget(event.target)) return;
    onRowClick(row);
  };

  const handleRowKeyDown = (row: T, event: React.KeyboardEvent<HTMLElement>) => {
    if (!onRowClick || isInteractiveTarget(event.target)) return;
    if (event.key === 'Enter' || event.key === ' ') {
      event.preventDefault();
      onRowClick(row);
    }
  };

  const isEmpty = !isLoading && data.length === 0;

  return (
    <div
      className={cn(
        '@container w-full rounded-xl border border-border-default bg-surface shadow-card overflow-hidden',
        className
      )}
    >
      {isEmpty ? (
        <div className="p-4">
          {emptyState ?? (
            <EmptyState
              title={emptyTitle}
              description={emptyDescription}
              className="border-none bg-transparent py-8"
            />
          )}
        </div>
      ) : (
        <>
          {/* Desktop / Wide Container Table (>= 640px) */}
          <div
            className={cn(
              'hidden @min-[640px]:block w-full overflow-x-auto',
              maxHeightClassName && cn('overflow-y-auto', maxHeightClassName)
            )}
          >
            <table className="w-full text-left text-sm text-ink tabular-nums border-collapse">
              <thead
                className={cn(
                  'bg-surface-subtle border-b border-border-default',
                  stickyHeader && 'sticky top-0 z-10'
                )}
              >
                <tr>
                  {columns.map((col) => (
                    <th
                      key={col.id}
                      scope="col"
                      className={cn(
                        'px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.06em] text-ink-muted bg-surface-subtle select-none whitespace-nowrap',
                        ALIGN_MAP[col.align ?? 'left'],
                        col.widthClass
                      )}
                    >
                      {col.header}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border-subtle">
                {isLoading
                  ? Array.from({ length: skeletonRows }).map((_, rowIdx) => (
                      <tr key={`skeleton-row-${rowIdx}`}>
                        {columns.map((col) => (
                          <td key={`skeleton-${rowIdx}-${col.id}`} className="px-4 py-3.5">
                            <Skeleton className="h-4 w-full max-w-[160px]" />
                          </td>
                        ))}
                      </tr>
                    ))
                  : data.map((row) => (
                      <tr
                        key={getRowKey(row)}
                        tabIndex={onRowClick ? 0 : undefined}
                        onClick={onRowClick ? (e) => handleRowActivate(row, e) : undefined}
                        onKeyDown={onRowClick ? (e) => handleRowKeyDown(row, e) : undefined}
                        className={cn(
                          'transition-colors duration-150 hover:bg-surface-subtle/70',
                          onRowClick &&
                            'cursor-pointer focus-visible:outline-hidden focus-visible:bg-primary-soft/40'
                        )}
                      >
                        {columns.map((col) => (
                          <td
                            key={col.id}
                            className={cn(
                              'px-4 py-3.5 align-middle text-xs text-ink',
                              ALIGN_MAP[col.align ?? 'left'],
                              col.widthClass
                            )}
                          >
                            {col.cell(row)}
                          </td>
                        ))}
                      </tr>
                    ))}
              </tbody>
            </table>
          </div>

          {/* Mobile / Narrow Container Card-Row Stack (< 640px) */}
          <div className="block @min-[640px]:hidden divide-y divide-border-subtle">
            {isLoading
              ? Array.from({ length: Math.min(skeletonRows, 4) }).map((_, idx) => (
                  <div key={`mobile-skeleton-${idx}`} className="p-4 space-y-2.5">
                    <Skeleton className="h-4 w-2/3" />
                    <Skeleton className="h-3.5 w-1/2" />
                    <Skeleton className="h-3.5 w-3/4" />
                  </div>
                ))
              : data.map((row) => (
                  <div
                    key={getRowKey(row)}
                    tabIndex={onRowClick ? 0 : undefined}
                    onClick={onRowClick ? (e) => handleRowActivate(row, e) : undefined}
                    onKeyDown={onRowClick ? (e) => handleRowKeyDown(row, e) : undefined}
                    className={cn(
                      'p-4 space-y-2.5 transition-colors hover:bg-surface-subtle/60',
                      onRowClick && 'cursor-pointer active:bg-surface-subtle'
                    )}
                  >
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0 flex-1 text-sm font-medium text-ink">
                        {primaryCol?.cell(row)}
                      </div>
                      {actionCol && <div className="shrink-0">{actionCol.cell(row)}</div>}
                    </div>

                    {mobileDetailCols.length > 0 && (
                      <dl className="grid grid-cols-1 gap-1.5 pt-1 text-xs">
                        {mobileDetailCols.map((col) => (
                          <div
                            key={col.id}
                            className="flex items-center justify-between gap-3 text-ink tabular-nums"
                          >
                            <dt className="text-[11px] font-medium text-ink-muted shrink-0">
                              {col.mobileLabel ?? col.header}
                            </dt>
                            <dd className="text-right min-w-0">{col.cell(row)}</dd>
                          </div>
                        ))}
                      </dl>
                    )}
                  </div>
                ))}
          </div>
        </>
      )}

      {pagination && <Pagination {...pagination} />}
    </div>
  );
}
