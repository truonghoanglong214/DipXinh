import React from 'react';
import { cn } from '@/shared/utils';

export interface TextareaProps extends React.TextareaHTMLAttributes<HTMLTextAreaElement> {
  isError?: boolean;
}

export const Textarea = React.forwardRef<HTMLTextAreaElement, TextareaProps>(
  ({ className, isError = false, disabled, rows = 3, ...props }, ref) => {
    return (
      <textarea
        ref={ref}
        rows={rows}
        disabled={disabled}
        aria-invalid={isError ? 'true' : undefined}
        className={cn(
          'w-full bg-surface text-ink border transition-colors duration-150 p-3 text-sm rounded-lg resize-y',
          'placeholder:text-ink-placeholder',
          'focus-visible:outline-hidden focus-visible:ring-2 focus-visible:ring-offset-1 focus-visible:ring-ring',
          isError
            ? 'border-status-danger focus-visible:ring-status-danger'
            : 'border-border-default hover:border-border-strong focus-visible:border-primary',
          disabled && 'bg-surface-subtle text-ink-muted cursor-not-allowed opacity-60',
          className
        )}
        {...props}
      />
    );
  }
);

Textarea.displayName = 'Textarea';
