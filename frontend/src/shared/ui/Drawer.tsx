import React, { useEffect, useId, useRef } from 'react';
import { cn } from '@/shared/utils';
import { X } from 'lucide-react';

export type DrawerSize = 'sm' | 'md' | 'lg' | 'xl';
export type DrawerSide = 'right' | 'left';

export interface DrawerProps {
  isOpen: boolean;
  onClose: () => void;
  title?: React.ReactNode;
  description?: React.ReactNode;
  headerExtra?: React.ReactNode;
  children: React.ReactNode;
  footer?: React.ReactNode;
  side?: DrawerSide;
  size?: DrawerSize;
  /** On small mobile viewports (< 640px), dock to the bottom as a sheet instead of full-height slide-over. */
  mobileSheet?: boolean;
  closeOnBackdropClick?: boolean;
  closeOnEscape?: boolean;
  initialFocusRef?: React.RefObject<HTMLElement | null>;
  className?: string;
}

const SIZE_MAP: Record<DrawerSize, string> = {
  sm: 'sm:max-w-[380px]',
  md: 'sm:max-w-[480px]',
  lg: 'sm:max-w-[580px]',
  xl: 'sm:max-w-[720px]',
};

/**
 * Operational slide-over Drawer built on native HTML `<dialog>` (`showModal()`).
 * Keeps header and contextual action footer sticky while the body scrolls independently.
 */
export const Drawer: React.FC<DrawerProps> = ({
  isOpen,
  onClose,
  title,
  description,
  headerExtra,
  children,
  footer,
  side = 'right',
  size = 'lg',
  mobileSheet = false,
  closeOnBackdropClick = true,
  closeOnEscape = true,
  initialFocusRef,
  className,
}) => {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const previousFocusRef = useRef<HTMLElement | null>(null);
  const titleId = useId();
  const descriptionId = useId();

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (isOpen) {
      if (document.activeElement instanceof HTMLElement) {
        previousFocusRef.current = document.activeElement;
      }
      if (!dialog.open) {
        dialog.showModal();
      }
      if (initialFocusRef?.current) {
        initialFocusRef.current.focus();
      }
    } else if (dialog.open) {
      dialog.close();
      previousFocusRef.current?.focus?.();
      previousFocusRef.current = null;
    }
  }, [isOpen, initialFocusRef]);

  useEffect(() => {
    return () => {
      const dialog = dialogRef.current;
      if (dialog?.open) {
        dialog.close();
      }
      previousFocusRef.current?.focus?.();
      previousFocusRef.current = null;
    };
  }, []);

  const alignmentClasses = mobileSheet
    ? side === 'right'
      ? 'items-end sm:items-stretch sm:justify-end'
      : 'items-end sm:items-stretch sm:justify-start'
    : side === 'right'
      ? 'justify-end'
      : 'justify-start';

  const panelPositionClasses = mobileSheet
    ? cn(
        'w-full max-h-[90dvh] rounded-t-2xl border-t sm:rounded-none sm:max-h-none sm:h-full sm:border-t-0',
        side === 'right' ? 'sm:border-l dx-slide-in-bottom sm:dx-slide-in-right' : 'sm:border-r dx-slide-in-bottom sm:dx-slide-in-left'
      )
    : cn(
        'w-full h-full',
        side === 'right' ? 'border-l dx-slide-in-right' : 'border-r dx-slide-in-left'
      );

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby={title ? titleId : undefined}
      aria-describedby={description ? descriptionId : undefined}
      onCancel={(e) => {
        e.preventDefault();
        if (closeOnEscape) {
          onClose();
        }
      }}
      onClick={(e) => {
        if (closeOnBackdropClick && e.target === dialogRef.current) {
          onClose();
        }
      }}
      className={cn('dx-drawer', alignmentClasses)}
    >
      {isOpen && (
        <div
          className={cn(
            'flex flex-col bg-surface border-border-default shadow-drawer overflow-hidden',
            SIZE_MAP[size],
            panelPositionClasses,
            className
          )}
        >
          {mobileSheet && (
            <div className="flex justify-center pt-2.5 pb-1 sm:hidden shrink-0" aria-hidden="true">
              <span className="w-10 h-1 rounded-full bg-border-strong" />
            </div>
          )}

          {(title || description || headerExtra) && (
            <div className="flex items-start justify-between gap-4 border-b border-border-default px-5 sm:px-6 py-4 bg-surface shrink-0">
              <div className="min-w-0 flex-1">
                {title && (
                  <h3 id={titleId} className="font-sans text-base font-semibold text-ink leading-snug">
                    {title}
                  </h3>
                )}
                {description && (
                  <p id={descriptionId} className="text-xs text-ink-muted mt-0.5 leading-normal">
                    {description}
                  </p>
                )}
                {headerExtra && <div className="mt-2.5">{headerExtra}</div>}
              </div>
              <button
                type="button"
                onClick={onClose}
                className="p-2 -mr-1.5 -mt-1 text-ink-muted hover:text-ink hover:bg-surface-subtle rounded-lg transition-colors cursor-pointer shrink-0"
                aria-label="Đóng ngăn kéo"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          )}

          <div className="flex-1 overflow-y-auto px-5 sm:px-6 py-5 text-sm text-ink">
            {children}
          </div>

          {footer && (
            <div className="flex items-center justify-end gap-2.5 px-5 sm:px-6 py-3.5 border-t border-border-default bg-surface-subtle shrink-0 pb-[max(0.875rem,env(safe-area-inset-bottom))]">
              {footer}
            </div>
          )}
        </div>
      )}
    </dialog>
  );
};
