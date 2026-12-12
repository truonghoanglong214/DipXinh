import React from 'react';
import { useNavigate } from 'react-router-dom';
import {
  Bell,
  ChevronRight,
  LogOut,
  Menu,
  Plus,
  Search,
  ShieldCheck,
  Store,
  User,
} from 'lucide-react';
import type { AuthUser } from '@/domains/auth';
import type { Shop, UserRole as DomainRole } from '@/shared/model/domain';
import { Button, PopoverMenu, type PopoverMenuItem } from '@/shared/ui';

export interface BreadcrumbItem {
  label: string;
  path: string;
}

export interface DashboardAlertSummary {
  id: string;
  label: string;
  path: string;
  unread?: boolean;
}

export interface DashboardTopBarProps {
  shop: Shop;
  user: AuthUser | null;
  currentRole: DomainRole;
  breadcrumbs: BreadcrumbItem[];
  alerts: DashboardAlertSummary[];
  unreadCount?: number;
  onAlertClick?: (alert: DashboardAlertSummary) => void;
  onMarkAllRead?: () => void;
  onOpenMobileSidebar: () => void;
  onOpenQuickLookup: () => void;
  onLogout: () => void;
}

const ROLE_LABELS: Record<DomainRole, string> = {
  PLATFORM_ADMIN: 'Admin Sàn',
  SHOP_OWNER: 'Chủ Cửa Hàng',
  SHOP_MANAGER: 'Quản Lý',
  SHOP_STAFF: 'Nhân Viên',
  CUSTOMER: 'Khách Hàng',
};

export const DashboardTopBar: React.FC<DashboardTopBarProps> = ({
  shop,
  user,
  currentRole,
  breadcrumbs,
  alerts,
  unreadCount = alerts.length,
  onAlertClick,
  onMarkAllRead,
  onOpenMobileSidebar,
  onOpenQuickLookup,
  onLogout,
}) => {
  const navigate = useNavigate();

  const alertMenuItems: PopoverMenuItem[] =
    alerts.length > 0
      ? [
          ...alerts.map((alert) => ({
            id: alert.id,
            label: alert.unread ? `• ${alert.label}` : alert.label,
            onClick: () => {
              onAlertClick?.(alert);
              navigate(alert.path);
            },
          })),
          ...(onMarkAllRead && unreadCount > 0
            ? [
                { id: 'notif-div', label: '', isDivider: true },
                {
                  id: 'mark-all-read',
                  label: 'Đánh dấu tất cả đã đọc',
                  onClick: () => onMarkAllRead(),
                },
              ]
            : []),
        ]
      : [
          {
            id: 'empty-alert',
            label: 'Không có thông báo mới',
            disabled: true,
          },
        ];

  const userMenuItems: PopoverMenuItem[] = [
    {
      id: 'switch-shop',
      label: 'Đổi cửa hàng làm việc',
      icon: <Store className="w-3.5 h-3.5" />,
      onClick: () => navigate('/dashboard/select-shop'),
    },
    {
      id: 'security',
      label: 'Bảo mật & Phiên đăng nhập',
      icon: <ShieldCheck className="w-3.5 h-3.5" />,
      onClick: () => navigate('/account/security'),
    },
    { id: 'div', label: '', isDivider: true },
    {
      id: 'logout',
      label: 'Đăng xuất',
      icon: <LogOut className="w-3.5 h-3.5" />,
      destructive: true,
      onClick: onLogout,
    },
  ];

  return (
    <header className="sticky top-0 z-30 h-16 bg-surface/95 backdrop-blur-md border-b border-border-default px-4 sm:px-6 flex items-center justify-between gap-3">
      {/* Left: Mobile Sidebar Toggle + Breadcrumbs */}
      <div className="flex items-center gap-2.5 min-w-0">
        <Button
          variant="ghost"
          size="iconSm"
          className="md:hidden shrink-0"
          onClick={onOpenMobileSidebar}
          aria-label="Mở menu quản trị"
        >
          <Menu className="w-5 h-5" />
        </Button>

        <nav
          aria-label="Đường dẫn phân cấp"
          className="hidden lg:flex items-center gap-1.5 text-xs text-ink-muted min-w-0"
        >
          {breadcrumbs.map((crumb, idx) => (
            <React.Fragment key={`${crumb.path}-${idx}`}>
              {idx > 0 && <ChevronRight className="w-3.5 h-3.5 text-ink-subtle shrink-0" />}
              <button
                type="button"
                onClick={() => navigate(crumb.path)}
                className={
                  idx === breadcrumbs.length - 1
                    ? 'font-semibold text-ink truncate cursor-default'
                    : 'hover:text-ink truncate cursor-pointer'
                }
              >
                {crumb.label}
              </button>
            </React.Fragment>
          ))}
        </nav>
      </div>

      {/* Center / Right: Command & QR Quick Lookup + Walk-in CTA + Alerts + Profile */}
      <div className="flex items-center gap-2 sm:gap-2.5 flex-1 lg:flex-initial justify-end min-w-0">
        {/* Global Command Quick Lookup Trigger */}
        <button
          type="button"
          onClick={onOpenQuickLookup}
          className="flex items-center justify-between gap-2.5 h-9 px-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-xs text-ink-muted transition-colors cursor-pointer w-full max-w-[260px] sm:max-w-[300px]"
        >
          <span className="flex items-center gap-2 min-w-0">
            <Search className="w-3.5 h-3.5 text-primary shrink-0" />
            <span className="truncate">Tìm mã đơn, tên sản phẩm, SĐT...</span>
          </span>
          <kbd className="hidden sm:inline-flex items-center px-1.5 py-0.5 rounded bg-surface border border-border-default font-mono text-[10px] text-ink-subtle shrink-0">
            ⌘K
          </kbd>
        </button>

        {/* Walk-in POS Primary CTA */}
        <Button
          variant="primary"
          size="sm"
          leftIcon={<Plus className="w-3.5 h-3.5" />}
          onClick={() => navigate(`/dashboard/${shop.slug}/orders?action=walkin`)}
          className="hidden sm:inline-flex shrink-0"
        >
          Đơn Walk-in
        </Button>

        {/* Operational Alerts Popover */}
        <PopoverMenu
          align="right"
          label="Cảnh báo vận hành trong ca"
          items={alertMenuItems}
          trigger={
            <Button
              variant="ghost"
              size="iconSm"
              aria-label={`Thông báo vận hành (${alerts.length})`}
              className="relative shrink-0"
            >
              <Bell className="w-4 h-4" />
              {unreadCount > 0 && (
                <span className="absolute -top-0.5 -right-0.5 min-w-4 h-4 px-1 rounded-full bg-status-danger text-[10px] font-mono font-bold text-white flex items-center justify-center tabular-nums">
                  {unreadCount > 9 ? '9+' : unreadCount}
                </span>
              )}
            </Button>
          }
        />

        {/* Account Menu */}
        <PopoverMenu
          align="right"
          label="Tài khoản người dùng"
          items={userMenuItems}
          trigger={
            <button
              type="button"
              className="inline-flex items-center gap-2 h-9 pl-2 pr-2.5 rounded-lg border border-border-default bg-surface hover:bg-surface-subtle transition-colors cursor-pointer shrink-0"
            >
              <span className="w-6 h-6 rounded-full bg-primary-soft text-primary flex items-center justify-center shrink-0">
                <User className="w-3.5 h-3.5" />
              </span>
              <span className="hidden md:block text-left leading-tight max-w-[120px]">
                <span className="block text-xs font-semibold text-ink truncate">
                  {user?.displayName || 'Nhân sự'}
                </span>
                <span className="block text-[10px] text-ink-muted truncate">
                  {ROLE_LABELS[currentRole]}
                </span>
              </span>
            </button>
          }
        />
      </div>
    </header>
  );
};
