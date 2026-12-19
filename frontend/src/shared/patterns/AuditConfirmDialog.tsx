import React, { useEffect, useId, useRef, useState } from 'react';
import { AlertCircle, AlertTriangle, ShieldCheck } from 'lucide-react';
import { Button, Dialog, FormField, Textarea } from '@/shared/ui';
import { cn } from '@/shared/utils';

export interface AuditConfirmPayload {
  reason: string;
}

export interface AuditConfirmDialogProps {
  isOpen: boolean;
  onClose: () => void;
  onConfirm: (payload: AuditConfirmPayload) => void | Promise<void>;
  title: string;
  description: string;
  reasonLabel?: string;
  reasonPlaceholder?: string;
  presetReasons?: string[];
  minReasonLength?: number;
  confirmLabel?: string;
  cancelLabel?: string;
  /** Optional explicit acknowledgement checkbox text required before confirming. */
  requireAcknowledgement?: string;
  variant?: 'danger' | 'warning' | 'primary';
  isLoading?: boolean;
  children?: React.ReactNode;
}

/**
 * Confirmation modal for sensitive, audit-logged operational actions
 * (e.g. CANCEL_NO_SHOW, WAIVE fees, DEPOSIT_OVERRIDE, stock adjustments).
 * Requires a non-empty audit reason meeting `minReasonLength` before submission.
 */
export const AuditConfirmDialog: React.FC<AuditConfirmDialogProps> = ({
  isOpen,
  onClose,
  onConfirm,
  title,
  description,
  reasonLabel = 'Lý do thực hiện (ghi vào nhật ký kiểm toán)',
  reasonPlaceholder = 'Nhập ghi chú chi tiết hoặc bằng chứng đã trao đổi với khách hàng...',
  presetReasons,
  minReasonLength = 8,
  confirmLabel = 'Xác nhận & Ghi nhận',
  cancelLabel = 'Hủy bỏ',
  requireAcknowledgement,
  variant = 'danger',
  isLoading = false,
  children,
}) => {
  const [reason, setReason] = useState('');
  const [acknowledged, setAcknowledged] = useState(false);
  const [touched, setTouched] = useState(false);
  const cancelBtnRef = useRef<HTMLButtonElement>(null);
  const ackId = useId();

  useEffect(() => {
    if (!isOpen) {
      setReason('');
      setAcknowledged(false);
      setTouched(false);
    }
  }, [isOpen]);

  const trimmedReason = reason.trim();
  const isReasonValid = trimmedReason.length >= minReasonLength;
  const isAckValid = !requireAcknowledgement || acknowledged;
  const canSubmit = isReasonValid && isAckValid && !isLoading;

  const errorMessage =
    touched && !isReasonValid
      ? `Vui lòng nhập tối thiểu ${minReasonLength} ký tự (hiện có ${trimmedReason.length}/${minReasonLength}).`
      : undefined;

  const variantConfig = {
    danger: {
      icon: <AlertTriangle className="w-5 h-5 text-status-danger" />,
      badgeBg: 'bg-status-danger-soft border border-status-danger-border',
      btnVariant: 'destructive' as const,
    },
    warning: {
      icon: <AlertCircle className="w-5 h-5 text-status-warning" />,
      badgeBg: 'bg-status-warning-soft border border-status-warning-border',
      btnVariant: 'primary' as const,
    },
    primary: {
      icon: <ShieldCheck className="w-5 h-5 text-primary" />,
      badgeBg: 'bg-primary-soft border border-primary-border',
      btnVariant: 'primary' as const,
    },
  }[variant];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setTouched(true);
    if (!canSubmit) return;
    await onConfirm({ reason: trimmedReason });
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      maxWidth="md"
      closeOnBackdropClick={!isLoading}
      closeOnEscape={!isLoading}
      initialFocusRef={variant === 'danger' ? cancelBtnRef : undefined}
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        <div className="flex gap-3.5">
          <div
            className={cn(
              'w-10 h-10 shrink-0 rounded-full flex items-center justify-center',
              variantConfig.badgeBg
            )}
          >
            {variantConfig.icon}
          </div>
          <div className="min-w-0">
            <h4 className="font-sans text-base font-semibold text-ink leading-snug">{title}</h4>
            <p className="text-xs text-ink-muted mt-1 leading-relaxed">{description}</p>
          </div>
        </div>

        {presetReasons && presetReasons.length > 0 && (
          <div className="space-y-1.5">
            <span className="text-[11px] font-medium text-ink-muted block">Chọn nhanh lý do phổ biến:</span>
            <div className="flex flex-wrap gap-1.5">
              {presetReasons.map((preset) => {
                const isSelected = trimmedReason === preset;
                return (
                  <button
                    key={preset}
                    type="button"
                    disabled={isLoading}
                    onClick={() => {
                      setReason(preset);
                      setTouched(true);
                    }}
                    className={cn(
                      'px-2.5 py-1 rounded-md text-[11px] font-medium border transition-colors cursor-pointer text-left',
                      isSelected
                        ? 'bg-primary-soft text-primary border-primary-border'
                        : 'bg-surface-subtle text-ink-muted border-border-default hover:text-ink hover:bg-surface-hover'
                    )}
                  >
                    {preset}
                  </button>
                );
              })}
            </div>
          </div>
        )}

        <FormField
          label={reasonLabel}
          required
          errorMessage={errorMessage}
          helperText={
            !errorMessage
              ? `Tối thiểu ${minReasonLength} ký tự · Được lưu bất biến trong nhật ký kiểm toán.`
              : undefined
          }
        >
          <Textarea
            rows={3}
            value={reason}
            disabled={isLoading}
            placeholder={reasonPlaceholder}
            onChange={(e) => setReason(e.target.value)}
            onBlur={() => setTouched(true)}
          />
        </FormField>

        {children}

        {requireAcknowledgement && (
          <label
            htmlFor={ackId}
            className="flex items-start gap-2.5 p-3 rounded-lg bg-surface-subtle border border-border-default cursor-pointer select-none"
          >
            <input
              id={ackId}
              type="checkbox"
              checked={acknowledged}
              disabled={isLoading}
              onChange={(e) => setAcknowledged(e.target.checked)}
              className="mt-0.5 h-4 w-4 rounded border-border-strong accent-primary cursor-pointer"
            />
            <span className="text-xs text-ink leading-relaxed">{requireAcknowledgement}</span>
          </label>
        )}

        <div className="flex items-center justify-end gap-2.5 pt-4 border-t border-border-default">
          <Button
            ref={cancelBtnRef}
            type="button"
            variant="outline"
            size="sm"
            onClick={onClose}
            disabled={isLoading}
          >
            {cancelLabel}
          </Button>
          <Button
            type="submit"
            variant={variantConfig.btnVariant}
            size="sm"
            disabled={!canSubmit}
            isLoading={isLoading}
          >
            {confirmLabel}
          </Button>
        </div>
      </form>
    </Dialog>
  );
};
