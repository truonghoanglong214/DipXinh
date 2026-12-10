import React, { useEffect, useId, useRef } from 'react';
import { cn } from '@/shared/utils';
import { X } from 'lucide-react';

export interface DialogProps {
  isOpen: boolean;
  onClose: () => void;
  title?: React.ReactNode;
  description?: React.ReactNode;
  children: React.ReactNode;
  footer?: React.ReactNode;
  maxWidth?: 'sm' | 'md' | 'lg' | 'xl' | '2xl';
  closeOnBackdropClick?: boolean;
  closeOnEscape?: boolean;
  initialFocusRef?: React.RefObject<HTMLElement | null>;
  className?: string;
}

const MAX_WIDTH_MAP: Record<NonNullable<DialogProps['maxWidth']>, string> = {
  sm: 'max-w-sm',
  md: 'max-w-md',
  lg: 'max-w-lg',
  xl: 'max-w-xl',
  '2xl': 'max-w-2xl',
};

/**
 * Modal dialog built on native HTML `<dialog>` (`showModal()`).
 * Renders in the browser top layer with built-in focus trapping, Esc handling,
 * inert background, and automatic CSS variable inheritance from `<TenantThemeScope>`.
 */
export const Dialog: React.FC<DialogProps> = ({
  isOpen,
  onClose,
  title,
  description,
  children,
  footer,
  maxWidth = 'md',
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
      className="dx-dialog"
    >
      {isOpen && (
        <div
          className={cn(
            'w-full max-h-[calc(100dvh-2rem)] flex flex-col bg-surface border border-border-default rounded-xl shadow-drawer overflow-hidden dx-scale-in',
            MAX_WIDTH_MAP[maxWidth],
            className
          )}
        >
          {(title || description) && (
            <div className="flex items-start justify-between gap-4 border-b border-border-default px-6 py-4 bg-surface-subtle shrink-0">
              <div className="min-w-0">
                {title && (
                  <h3 id={titleId} className="font-sans text-base font-semibold text-ink leading-snug">
                    {title}
                  </h3>
                )}
                {description && (
                  <p id={descriptionId} className="text-xs text-ink-muted mt-1 leading-normal">
                    {description}
                  </p>
                )}
              </div>
              <button
                type="button"
                onClick={onClose}
                className="p-1.5 -mr-1 text-ink-muted hover:text-ink rounded-md transition-colors hover:bg-surface cursor-pointer shrink-0"
                aria-label="Đóng hộp thoại"
              >
                <X className="w-4 h-4" />
              </button>
            </div>
          )}

          <div className="p-6 text-sm text-ink overflow-y-auto flex-1">{children}</div>

          {footer && (
            <div className="flex items-center justify-end gap-3 px-6 py-3.5 border-t border-border-default bg-surface-subtle shrink-0">
              {footer}
            </div>
          )}
        </div>
      )}
    </dialog>
  );
};
