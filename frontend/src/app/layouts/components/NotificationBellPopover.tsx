import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  AlertTriangle,
  Bell,
  CalendarClock,
  CheckCheck,
  ShoppingBag,
  Wallet,
} from 'lucide-react';
import { Button } from '@/shared/ui';

export interface DashboardAlertSummary {
  id: string;
  label: string;
  title?: string;
  message?: string;
  templateCode?: string;
  createdAt?: string;
  path: string;
  unread?: boolean;
}

interface NotificationBellPopoverProps {
  alerts: DashboardAlertSummary[];
  unreadCount: number;
  onAlertClick?: (alert: DashboardAlertSummary) => void;
  onMarkAllRead?: () => void;
  onNavigate: (path: string) => void;
}

function formatRelativeTimeVi(iso?: string): string {
  if (!iso) return '';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '';
  const diffSec = Math.floor((Date.now() - date.getTime()) / 1000);
  if (diffSec < 60) return 'Vừa xong';
  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin} phút trước`;
  const diffHour = Math.floor(diffMin / 60);
  if (diffHour < 24) return `${diffHour} giờ trước`;
  const diffDay = Math.floor(diffHour / 24);
  if (diffDay === 1) return 'Hôm qua';
  if (diffDay < 7) return `${diffDay} ngày trước`;
  return date.toLocaleString('vi-VN', {
    day: '2-digit',
    month: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function getAlertVisual(alert: DashboardAlertSummary): {
  icon: React.ReactNode;
  containerClass: string;
} {
  const haystack = `${alert.templateCode || ''} ${alert.title || alert.label}`.toLowerCase();

  if (
    haystack.includes('overdue') ||
    haystack.includes('quá hạn') ||
    haystack.includes('expired') ||
    haystack.includes('hủy') ||
    haystack.includes('cancel')
  ) {
    return {
      icon: <AlertTriangle className="w-4 h-4" />,
      containerClass: 'bg-status-danger-soft text-status-danger border border-status-danger/20',
    };
  }

  if (
    haystack.includes('payment') ||
    haystack.includes('transfer') ||
    haystack.includes('deposit') ||
    haystack.includes('chuyển khoản') ||
    haystack.includes('cọc')
  ) {
    return {
      icon: <Wallet className="w-4 h-4" />,
      containerClass: 'bg-status-success-soft text-status-success border border-status-success/20',
    };
  }

  if (
    haystack.includes('fitting') ||
    haystack.includes('appointment') ||
    haystack.includes('thử đồ') ||
    haystack.includes('lịch hẹn')
  ) {
    return {
      icon: <CalendarClock className="w-4 h-4" />,
      containerClass: 'bg-status-warning-soft text-status-warning border border-status-warning/20',
    };
  }

  if (
    haystack.includes('order') ||
    haystack.includes('đơn') ||
    haystack.includes('rental') ||
    haystack.includes('sale')
  ) {
    return {
      icon: <ShoppingBag className="w-4 h-4" />,
      containerClass: 'bg-primary-soft text-primary border border-primary/20',
    };
  }

  return {
    icon: <Bell className="w-4 h-4" />,
    containerClass: 'bg-surface-subtle text-ink-muted border border-border-default',
  };
}

export const NotificationBellPopover: React.FC<NotificationBellPopoverProps> = ({
  alerts,
  unreadCount,
  onAlertClick,
  onMarkAllRead,
  onNavigate,
}) => {
  const [isOpen, setIsOpen] = useState(false);
  const [filter, setFilter] = useState<'all' | 'unread'>('all');
  const rootRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!isOpen) return;
    const handleOutside = (event: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setIsOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setIsOpen(false);
      }
    };
    document.addEventListener('mousedown', handleOutside);
    document.addEventListener('keydown', handleKeyDown);
    return () => {
      document.removeEventListener('mousedown', handleOutside);
      document.removeEventListener('keydown', handleKeyDown);
    };
  }, [isOpen]);

  const visibleAlerts = useMemo(() => {
    if (filter === 'unread') {
      return alerts.filter((a) => a.unread);
    }
    return alerts;
  }, [alerts, filter]);

  return (
    <div ref={rootRef} className="relative shrink-0">
      <Button
        type="button"
        variant="ghost"
        size="iconSm"
        onClick={() => setIsOpen((prev) => !prev)}
        aria-label={`Thông báo vận hành (${unreadCount} chưa đọc)`}
        aria-expanded={isOpen}
        aria-haspopup="dialog"
        className={`relative shrink-0 ${isOpen ? 'bg-surface-subtle text-ink' : ''}`}
      >
        <Bell className="w-4 h-4" />
        {unreadCount > 0 && (
          <span className="absolute -top-0.5 -right-0.5 min-w-4 h-4 px-1 rounded-full bg-status-danger text-[10px] font-mono font-bold text-white flex items-center justify-center tabular-nums shadow-sm">
            {unreadCount > 99 ? '99+' : unreadCount}
          </span>
        )}
      </Button>

      {isOpen && (
        <div
          role="dialog"
          aria-label="Trung tâm thông báo vận hành"
          className="fixed sm:absolute right-3 sm:right-0 left-3 sm:left-auto top-16 sm:top-full sm:mt-2 z-50 sm:w-[400px] max-w-[calc(100vw-24px)] rounded-2xl border border-border-default bg-surface shadow-2xl overflow-hidden flex flex-col max-h-[min(78vh,540px)]"
        >
          {/* Header */}
          <div className="px-4 pt-3.5 pb-2.5 border-b border-border-subtle space-y-2.5 bg-surface">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <h2 className="text-sm font-bold text-ink">Thông báo</h2>
                {unreadCount > 0 ? (
                  <span className="px-2 py-0.5 rounded-full bg-primary-soft text-primary text-[11px] font-semibold tabular-nums">
                    {unreadCount} mới
                  </span>
                ) : (
                  <span className="text-[11px] text-ink-muted">Đã đọc hết</span>
                )}
              </div>

              {onMarkAllRead && unreadCount > 0 && (
                <button
                  type="button"
                  onClick={() => onMarkAllRead()}
                  className="inline-flex items-center gap-1 text-xs font-medium text-primary hover:underline cursor-pointer shrink-0"
                >
                  <CheckCheck className="w-3.5 h-3.5" />
                  Đọc tất cả
                </button>
              )}
            </div>

            {/* Filter Tabs */}
            <div className="flex items-center gap-1 bg-surface-subtle p-0.5 rounded-lg w-fit">
              <button
                type="button"
                onClick={() => setFilter('all')}
                className={`px-3 py-1 rounded-md text-xs font-medium transition-colors cursor-pointer ${
                  filter === 'all'
                    ? 'bg-surface text-ink shadow-xs font-semibold'
                    : 'text-ink-muted hover:text-ink'
                }`}
              >
                Tất cả ({alerts.length})
              </button>
              <button
                type="button"
                onClick={() => setFilter('unread')}
                className={`px-3 py-1 rounded-md text-xs font-medium transition-colors cursor-pointer ${
                  filter === 'unread'
                    ? 'bg-surface text-ink shadow-xs font-semibold'
                    : 'text-ink-muted hover:text-ink'
                }`}
              >
                Chưa đọc ({unreadCount})
              </button>
            </div>
          </div>

          {/* Notification List */}
          <div className="overflow-y-auto divide-y divide-border-subtle flex-1">
            {visibleAlerts.length === 0 ? (
              <div className="py-12 px-6 text-center space-y-2">
                <div className="w-10 h-10 rounded-full bg-surface-subtle text-ink-muted flex items-center justify-center mx-auto">
                  <Bell className="w-5 h-5" />
                </div>
                <p className="text-sm font-medium text-ink">
                  {filter === 'unread' ? 'Bạn đã đọc hết thông báo' : 'Chưa có thông báo nào'}
                </p>
                <p className="text-xs text-ink-muted">
                  Các đơn thuê mới, báo chuyển khoản, lịch hẹn thử đồ và cảnh báo quá hạn sẽ hiện tại đây.
                </p>
              </div>
            ) : (
              visibleAlerts.map((alert) => {
                const { icon, containerClass } = getAlertVisual(alert);
                const title = alert.title || alert.label;
                const timeText = formatRelativeTimeVi(alert.createdAt);

                return (
                  <button
                    key={alert.id}
                    type="button"
                    onClick={() => {
                      onAlertClick?.(alert);
                      setIsOpen(false);
                      onNavigate(alert.path);
                    }}
                    className={`w-full text-left px-4 py-3 flex items-start gap-3 transition-colors cursor-pointer hover:bg-surface-subtle/80 ${
                      alert.unread ? 'bg-primary-soft/25' : 'bg-surface'
                    }`}
                  >
                    <div
                      className={`w-9 h-9 rounded-xl flex items-center justify-center shrink-0 mt-0.5 ${containerClass}`}
                    >
                      {icon}
                    </div>

                    <div className="flex-1 min-w-0 space-y-1">
                      <div className="flex items-start justify-between gap-2">
                        <p
                          className={`text-xs leading-snug break-words ${
                            alert.unread ? 'font-semibold text-ink' : 'font-medium text-ink/90'
                          }`}
                        >
                          {title}
                        </p>
                        {alert.unread && (
                          <span
                            className="w-2 h-2 rounded-full bg-primary shrink-0 mt-1.5"
                            aria-label="Chưa đọc"
                          />
                        )}
                      </div>

                      {alert.message && (
                        <p className="text-xs text-ink-muted leading-relaxed break-words line-clamp-3">
                          {alert.message}
                        </p>
                      )}

                      {timeText && (
                        <p className="text-[11px] text-ink-muted/80 tabular-nums">
                          {timeText}
                        </p>
                      )}
                    </div>
                  </button>
                );
              })
            )}
          </div>
        </div>
      )}
    </div>
  );
};
