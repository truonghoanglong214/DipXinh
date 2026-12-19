import React from 'react';
import { NavLink } from 'react-router-dom';
import {
  CalendarClock,
  ClipboardList,
  ExternalLink,
  LayoutDashboard,
  LifeBuoy,
  MessageSquare,
  Package,
  PanelLeftClose,
  PanelLeftOpen,
  Settings,
  Store,
  Users,
  Wallet,
} from 'lucide-react';
import { type DomainRole } from '@/domains/auth';
import type { Shop, SubscriptionQuotaSummary } from '@/domains/tenant';
import { Badge } from '@/shared/ui';
import { cn } from '@/shared/utils';

export interface DashboardNavItem {
  id: string;
  label: string;
  path: string;
  icon: React.ReactNode;
  exact?: boolean;
  badgeCount?: number;
}

export interface DashboardSidebarProps {
  shop: Shop;
  shops: Shop[];
  currentRole: DomainRole;
  quota: SubscriptionQuotaSummary | null;
  pendingOrdersCount: number;
  unreadInboxCount?: number;
  isCollapsed: boolean;
  onToggleCollapse?: () => void;
  onSelectShop: (shopId: string) => void;
  onOpenCreateShop: () => void;
  onNavigateItem?: () => void;
  showCollapseControl?: boolean;
}

export function buildDashboardNavItems(
  shopSlug: string,
  role: DomainRole,
  pendingOrdersCount: number,
  unreadInboxCount = 0
): { primary: DashboardNavItem[]; settings: DashboardNavItem[] } {
  const isStaff = role === 'SHOP_STAFF';

  const primary: DashboardNavItem[] = [
    {
      id: 'overview',
      label: 'Bàn làm việc',
      path: `/dashboard/${shopSlug}`,
      icon: <LayoutDashboard className="w-4 h-4" />,
      exact: true,
    },
    {
      id: 'orders',
      label: 'Đơn hàng & Giao nhận',
      path: `/dashboard/${shopSlug}/orders`,
      icon: <ClipboardList className="w-4 h-4" />,
      badgeCount: pendingOrdersCount > 0 ? pendingOrdersCount : undefined,
    },
    {
      id: 'inbox',
      label: 'Hộp thư Khách hàng',
      path: `/dashboard/${shopSlug}/inbox`,
      icon: <MessageSquare className="w-4 h-4" />,
      badgeCount: unreadInboxCount > 0 ? unreadInboxCount : undefined,
    },
    {
      id: 'schedule',
      label: 'Lịch trống & Thử đồ',
      path: `/dashboard/${shopSlug}/schedule`,
      icon: <CalendarClock className="w-4 h-4" />,
    },
    {
      id: 'inventory',
      label: 'Sản phẩm & Tồn kho',
      path: `/dashboard/${shopSlug}/inventory`,
      icon: <Package className="w-4 h-4" />,
    },
    ...(isStaff
      ? []
      : [
          {
            id: 'finance',
            label: 'Tài chính & Cọc',
            path: `/dashboard/${shopSlug}/finance`,
            icon: <Wallet className="w-4 h-4" />,
          },
        ]),
    {
      id: 'customers-staff',
      label: isStaff ? 'Khách hàng' : 'Khách hàng & Nhân sự',
      path: `/dashboard/${shopSlug}/customers-staff`,
      icon: <Users className="w-4 h-4" />,
    },
  ];

  const settings: DashboardNavItem[] = isStaff
    ? []
    : [
        {
          id: 'settings',
          label: 'Cấu hình Shop',
          path: `/dashboard/${shopSlug}/settings`,
          icon: <Settings className="w-4 h-4" />,
        },
        {
          id: 'support',
          label: 'Hỗ trợ & Báo lỗi',
          path: `/dashboard/${shopSlug}/support`,
          icon: <LifeBuoy className="w-4 h-4" />,
        },
      ];

  return { primary, settings };
}

export const DashboardSidebar: React.FC<DashboardSidebarProps> = ({
  shop,
  shops,
  currentRole,
  quota,
  pendingOrdersCount,
  unreadInboxCount = 0,
  isCollapsed,
  onToggleCollapse,
  onSelectShop,
  onOpenCreateShop,
  onNavigateItem,
  showCollapseControl = true,
}) => {
  const { primary, settings } = buildDashboardNavItems(
    shop.slug,
    currentRole,
    pendingOrdersCount,
    unreadInboxCount
  );

  const productPercent =
    quota && quota.productLimit > 0
      ? Math.min(100, Math.round((quota.productUsed / quota.productLimit) * 100))
      : 0;
  const quotaBarColor =
    quota?.status === 'RESTRICTED' || quota?.status === 'SUSPENDED' || productPercent >= 100
      ? 'bg-status-danger'
      : quota?.status === 'GRACE_PERIOD' || productPercent >= 80
        ? 'bg-status-warning'
        : 'bg-primary';

  return (
    <div className="flex flex-col h-full bg-surface select-none">
      {/* Brand Header + Collapse Toggle */}
      <div
        className={cn(
          'h-16 border-b border-border-default flex items-center shrink-0 px-3.5',
          isCollapsed ? 'justify-center' : 'justify-between gap-2'
        )}
      >
        <div className="flex items-center gap-2.5 min-w-0">
          {shop.logoUrl ? (
            <img
              src={shop.logoUrl}
              alt={shop.name}
              title={shop.name}
              className="w-8 h-8 rounded-lg object-cover shrink-0 border border-border-default shadow-card"
            />
          ) : (
            <div
              className="w-8 h-8 rounded-lg flex items-center justify-center text-white font-semibold text-xs shrink-0 shadow-card"
              style={{ backgroundColor: shop.accentColor || '#713F4B' }}
              title={shop.name}
            >
              {shop.name.charAt(0)}
            </div>
          )}
          {!isCollapsed && (
            <div className="min-w-0">
              <span className="font-semibold text-xs text-ink truncate block leading-tight">
                {shop.name}
              </span>
              <span className="text-[10px] font-mono text-ink-muted truncate block mt-0.5">
                /{shop.slug}
              </span>
            </div>
          )}
        </div>

        {showCollapseControl && onToggleCollapse && !isCollapsed && (
          <button
            type="button"
            onClick={onToggleCollapse}
            aria-label="Thu gọn thanh bên"
            title="Thu gọn thanh bên"
            className="p-1.5 rounded-md text-ink-muted hover:text-ink hover:bg-surface-subtle transition-colors cursor-pointer shrink-0"
          >
            <PanelLeftClose className="w-4 h-4" />
          </button>
        )}
      </div>

      {/* Expand button when collapsed */}
      {showCollapseControl && onToggleCollapse && isCollapsed && (
        <div className="px-2 pt-2.5 flex justify-center shrink-0">
          <button
            type="button"
            onClick={onToggleCollapse}
            aria-label="Mở rộng thanh bên"
            title="Mở rộng thanh bên"
            className="p-2 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-subtle transition-colors cursor-pointer"
          >
            <PanelLeftOpen className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* Workspace / Shop Switcher */}
      {!isCollapsed && (
        <div className="px-3 py-2.5 border-b border-border-subtle bg-surface-subtle/40 space-y-1.5 shrink-0">
          <div className="flex items-center justify-between text-[10px] font-semibold uppercase tracking-wider text-ink-muted">
            <span>Cửa hàng</span>
            <NavLink
              to="/dashboard/select-shop"
              onClick={onNavigateItem}
              className="text-primary hover:underline normal-case font-medium"
            >
              Tất cả →
            </NavLink>
          </div>
          <select
            aria-label="Chuyển cửa hàng đang quản lý"
            value={shop.id}
            onChange={(e) => {
              if (e.target.value === '__NEW_SHOP__') {
                onOpenCreateShop();
                return;
              }
              onSelectShop(e.target.value);
            }}
            className="w-full h-8 text-xs font-medium text-ink bg-surface border border-border-default rounded-md px-2 focus:border-primary focus:outline-none cursor-pointer"
          >
            {shops.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name} ({s.plan})
              </option>
            ))}
            {currentRole !== 'SHOP_STAFF' && (
              <option value="__NEW_SHOP__">+ Mở cửa hàng mới...</option>
            )}
          </select>
        </div>
      )}

      {/* 6 Primary Operational Groups + Bottom Settings */}
      <nav
        aria-label="Điều hướng quản trị cửa hàng"
        className="flex-1 overflow-y-auto px-2.5 py-3 flex flex-col justify-between gap-4"
      >
        <div className="space-y-1">
          {primary.map((item) => (
            <NavLink
              key={item.id}
              to={item.path}
              end={item.exact}
              onClick={onNavigateItem}
              title={item.label}
              className={({ isActive }) =>
                cn(
                  'flex items-center gap-2.5 rounded-lg text-xs font-medium transition-colors',
                  isCollapsed ? 'justify-center h-10 px-0' : 'px-3 py-2',
                  isActive
                    ? 'bg-primary text-primary-foreground font-semibold shadow-card'
                    : 'text-ink-muted hover:text-ink hover:bg-surface-subtle'
                )
              }
            >
              {({ isActive }) => (
                <>
                  <span className="shrink-0 relative">
                    {item.icon}
                    {isCollapsed && item.badgeCount !== undefined && (
                      <span
                        aria-hidden="true"
                        className="absolute -top-1 -right-1 w-2 h-2 rounded-full bg-status-warning"
                      />
                    )}
                  </span>
                  {!isCollapsed && (
                    <>
                      <span className="truncate flex-1">{item.label}</span>
                      {item.badgeCount !== undefined && (
                        <span
                          className={cn(
                            'px-1.5 py-0.2 rounded-full text-[10px] font-mono tabular-nums',
                            isActive
                              ? 'bg-primary-foreground/20 text-primary-foreground'
                              : 'bg-status-warning-soft text-status-warning-text border border-status-warning-border'
                          )}
                        >
                          {item.badgeCount}
                        </span>
                      )}
                    </>
                  )}
                </>
              )}
            </NavLink>
          ))}
        </div>

        {settings.length > 0 && (
          <div className="pt-3 border-t border-border-subtle space-y-1">
            {settings.map((item) => (
              <NavLink
                key={item.id}
                to={item.path}
                onClick={onNavigateItem}
                title={item.label}
                className={({ isActive }) =>
                  cn(
                    'flex items-center gap-2.5 rounded-lg text-xs font-medium transition-colors',
                    isCollapsed ? 'justify-center h-10 px-0' : 'px-3 py-2',
                    isActive
                      ? 'bg-primary text-primary-foreground font-semibold shadow-card'
                      : 'text-ink-muted hover:text-ink hover:bg-surface-subtle'
                  )
                }
              >
                <span className="shrink-0">{item.icon}</span>
                {!isCollapsed && <span className="truncate">{item.label}</span>}
              </NavLink>
            ))}
          </div>
        )}
      </nav>

      {/* Real Quota Card & Public Storefront Link */}
      <div className="p-2.5 border-t border-border-default bg-surface-subtle/40 space-y-2 shrink-0">
        {!isCollapsed && quota && (
          <div className="p-2.5 rounded-lg border border-border-default bg-surface space-y-1.5">
            <div className="flex items-center justify-between gap-2">
              <span className="text-[10px] font-semibold uppercase tracking-wider text-ink-muted">
                {quota.planName}
              </span>
              <Badge
                tone={
                  quota.status === 'RESTRICTED' || quota.status === 'SUSPENDED'
                    ? 'danger'
                    : quota.status === 'GRACE_PERIOD'
                      ? 'warning'
                      : 'primary'
                }
                size="sm"
              >
                {quota.planCode}
              </Badge>
            </div>
            <div className="w-full bg-surface-hover rounded-full h-1.5 overflow-hidden">
              <div
                className={cn('h-full rounded-full transition-all duration-300', quotaBarColor)}
                style={{ width: `${productPercent}%` }}
              />
            </div>
            <div className="text-[10px] text-ink-muted font-mono tabular-nums flex items-center justify-between">
              <span>
                SP: {quota.productUsed}/{quota.productLimit}
              </span>
              <span>
                NV: {quota.staffUsed}/{quota.staffLimit}
              </span>
            </div>
          </div>
        )}

        <NavLink
          to={`/shop/${shop.slug}`}
          onClick={onNavigateItem}
          title="Mở Storefront công khai của cửa hàng"
          className={cn(
            'flex items-center rounded-lg border border-border-default bg-surface hover:bg-surface-subtle text-xs font-medium text-ink transition-colors',
            isCollapsed ? 'justify-center h-9 px-0' : 'justify-between px-3 py-2'
          )}
        >
          <span className="flex items-center gap-2 min-w-0">
            <Store className="w-3.5 h-3.5 text-primary shrink-0" />
            {!isCollapsed && <span className="truncate">Xem Storefront</span>}
          </span>
          {!isCollapsed && <ExternalLink className="w-3 h-3 text-ink-muted shrink-0" />}
        </NavLink>
      </div>
    </div>
  );
};
