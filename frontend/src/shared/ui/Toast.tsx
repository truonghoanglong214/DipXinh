import React from 'react';
import { cn } from '@/shared/utils';
import { CheckCircle2, AlertCircle, AlertTriangle, Info, X } from 'lucide-react';

export type ToastType = 'success' | 'error' | 'warning' | 'info';

export interface ToastItem {
  id: string;
  type: ToastType;
  title: string;
  description?: string;
}

export interface ToastProps {
  toast: ToastItem;
  onDismiss: (id: string) => void;
}

export const Toast: React.FC<ToastProps> = ({ toast, onDismiss }) => {
  const config = {
    success: {
      icon: <CheckCircle2 className="w-4 h-4 text-status-success shrink-0" />,
      border: 'border-status-success-border',
    },
    error: {
      icon: <AlertCircle className="w-4 h-4 text-status-danger shrink-0" />,
      border: 'border-status-danger-border',
    },
    warning: {
      icon: <AlertTriangle className="w-4 h-4 text-status-warning shrink-0" />,
      border: 'border-status-warning-border',
    },
    info: {
      icon: <Info className="w-4 h-4 text-status-info shrink-0" />,
      border: 'border-status-info-border',
    },
  }[toast.type];

  return (
    <div
      role="status"
      aria-live="polite"
      className={cn(
        'flex items-start gap-3 w-80 max-w-full rounded-xl border bg-surface p-3.5 shadow-popover dx-slide-in-top',
        config.border
      )}
    >
      <div className="mt-0.5">{config.icon}</div>
      <div className="flex-1 min-w-0">
        <h5 className="text-xs font-semibold text-ink leading-tight">{toast.title}</h5>
        {toast.description && (
          <p className="text-[11px] text-ink-muted mt-0.5 leading-normal">{toast.description}</p>
        )}
      </div>
      <button
        type="button"
        onClick={() => onDismiss(toast.id)}
        className="text-ink-subtle hover:text-ink p-1 rounded transition-colors cursor-pointer"
        aria-label="Đóng thông báo"
      >
        <X className="w-3.5 h-3.5" />
      </button>
    </div>
  );
};
