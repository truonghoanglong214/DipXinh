import React from 'react';
import { cn } from '@/shared/utils';

export interface LoadingStateProps {
  message?: string;
  className?: string;
  size?: 'sm' | 'md' | 'lg';
}

export const LoadingState: React.FC<LoadingStateProps> = ({
  message = 'Đang tải dữ liệu...',
  className,
  size = 'md',
}) => {
  const sizeClasses = {
    sm: 'w-5 h-5 border-2',
    md: 'w-8 h-8 border-2',
    lg: 'w-11 h-11 border-3',
  };

  return (
    <div
      role="status"
      aria-live="polite"
      className={cn('flex flex-col items-center justify-center p-8 text-center', className)}
    >
      <div
        className={cn(
          'rounded-full animate-spin border-border-default border-t-primary',
          sizeClasses[size]
        )}
      />
      {message && <p className="text-xs text-ink-muted mt-3 font-medium">{message}</p>}
    </div>
  );
};
