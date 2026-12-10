import React from 'react';
import { cn } from '@/shared/utils';
import { AlertCircle, RotateCcw } from 'lucide-react';
import { Button } from './Button';

export interface ErrorStateProps {
  title?: string;
  message: string;
  onRetry?: () => void;
  className?: string;
  compact?: boolean;
}

export const ErrorState: React.FC<ErrorStateProps> = ({
  title = 'Không thể tải dữ liệu',
  message,
  onRetry,
  className,
  compact = false,
}) => {
  if (compact) {
    return (
      <div
        role="alert"
        className={cn(
          'flex items-center justify-between gap-3 p-3 rounded-lg border border-status-danger-border bg-status-danger-soft text-xs text-status-danger-text',
          className
        )}
      >
        <div className="flex items-center gap-2 min-w-0">
          <AlertCircle className="w-4 h-4 text-status-danger shrink-0" />
          <span className="truncate">{message}</span>
        </div>
        {onRetry && (
          <button
            type="button"
            onClick={onRetry}
            className="font-medium text-status-danger-text hover:underline shrink-0 cursor-pointer"
          >
            Thử lại
          </button>
        )}
      </div>
    );
  }

  return (
    <div
      role="alert"
      className={cn(
        'flex flex-col items-center justify-center text-center p-8 md:p-10',
        'rounded-xl border border-status-danger-border bg-status-danger-soft/60',
        className
      )}
    >
      <div className="w-11 h-11 rounded-xl bg-status-danger-soft border border-status-danger-border flex items-center justify-center text-status-danger mb-3.5">
        <AlertCircle className="w-5 h-5 stroke-[1.5]" />
      </div>
      <h4 className="font-sans text-sm font-semibold text-status-danger-text leading-snug">{title}</h4>
      <p className="text-xs text-status-danger-text/80 max-w-md mt-1.5 leading-relaxed">{message}</p>
      {onRetry && (
        <div className="mt-4">
          <Button
            variant="outline"
            size="sm"
            onClick={onRetry}
            leftIcon={<RotateCcw className="w-3.5 h-3.5" />}
          >
            Thử tải lại
          </Button>
        </div>
      )}
    </div>
  );
};
