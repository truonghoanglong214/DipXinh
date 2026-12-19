import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Navigate, Outlet, useLocation, useNavigate, useParams } from 'react-router-dom';
import { AlertTriangle } from 'lucide-react';
import { useAuth, type DomainRole } from '@/domains/auth';
import { reportingApi, type NotificationDto } from '@/domains/reporting';
import { chatApi } from '@/domains/support';
import { mapBackendShopToShop, shopApi, type Shop, type SubscriptionQuotaSummary } from '@/domains/tenant';
import { CreateShopDialog } from '@/features/dashboard/customers-staff/CreateShopDialog';
import { Drawer, LoadingState } from '@/shared/ui';
import { cn } from '@/shared/utils';
import {
  buildDashboardNavItems,
  DashboardSidebar,
} from './components/DashboardSidebar';
import {
  DashboardTopBar,
  type BreadcrumbItem,
  type DashboardAlertSummary,
} from './components/DashboardTopBar';
import { QuickLookupDialog } from './components/QuickLookupDialog';

const SIDEBAR_STORAGE_KEY = 'dx_sidebar_collapsed';

export const ShopDashboardLayout: React.FC = () => {
  const { shopSlug } = useParams<{ shopSlug: string }>();
  const location = useLocation();
  const navigate = useNavigate();
  const { user, shops, isLoading: authLoading, logout, switchShop, refreshShops } = useAuth();

  const [isMobileSidebarOpen, setIsMobileSidebarOpen] = useState(false);
  const [isQuickLookupOpen, setIsQuickLookupOpen] = useState(false);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [quota, setQuota] = useState<SubscriptionQuotaSummary | null>(null);
  const [notifications, setNotifications] = useState<NotificationDto[]>([]);
  const [unreadCount, setUnreadCount] = useState(0);
  const [unreadInboxCount, setUnreadInboxCount] = useState(0);
  const [pendingOrdersCount, setPendingOrdersCount] = useState(0);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === 'true';
    } catch {
      return false;
    }
  });

  // Global Cmd+K / Ctrl+K shortcut for Command Quick Lookup
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setIsQuickLookupOpen((prev) => !prev);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, []);

  const mappedShops: Shop[] = useMemo(() => shops.map(mapBackendShopToShop), [shops]);
  const matchedBackendShop = useMemo(
    () => shops.find((s) => s.slug === shopSlug),
    [shops, shopSlug]
  );
  const shop: Shop | undefined = useMemo(
    () => (shopSlug ? mappedShops.find((s) => s.slug === shopSlug) : mappedShops[0]),
    [mappedShops, shopSlug]
  );

  const currentRole: DomainRole = user?.platformAdmin
    ? 'PLATFORM_ADMIN'
    : matchedBackendShop?.roleCode === 'OWNER'
      ? 'SHOP_OWNER'
      : matchedBackendShop?.roleCode === 'MANAGER'
        ? 'SHOP_MANAGER'
        : 'SHOP_STAFF';

  useEffect(() => {
    if (shop?.slug) {
      switchShop(shop.slug);
    }
  }, [shop?.slug, switchShop]);

  useEffect(() => {
    if (!shop?.id) return;
    let active = true;
    shopApi
      .getSubscriptionQuota(shop.id)
      .then((summary) => {
        if (active) setQuota(summary);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [shop?.id, location.pathname]);

  const fetchNotificationsAndDesk = useCallback(() => {
    if (!shop?.id) return;
    reportingApi
      .listNotifications(shop.id)
      .then((res) => {
        setNotifications(res.items);
        setUnreadCount(res.unreadCount);
      })
      .catch(() => {});
    reportingApi
      .getTodayDesk(shop.id)
      .then((desk) => {
        setPendingOrdersCount((desk.pendingRentalOrders || 0) + (desk.pendingSaleOrders || 0));
      })
      .catch(() => {});
    chatApi
      .getUnreadCount(shop.id)
      .then((res) => {
        setUnreadInboxCount(res.unreadCount || 0);
      })
      .catch(() => {});
  }, [shop?.id]);

  useEffect(() => {
    if (!shop?.id) return;
    fetchNotificationsAndDesk();
    const timer = window.setInterval(fetchNotificationsAndDesk, 45_000);
    return () => {
      window.clearInterval(timer);
    };
  }, [shop?.id, location.pathname, fetchNotificationsAndDesk]);

  const toggleCollapse = () => {
    setIsCollapsed((prev) => {
      const next = !prev;
      try {
        window.localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
      } catch {
        // Ignore storage errors
      }
      return next;
    });
  };

  const liveAlerts = useMemo<DashboardAlertSummary[]>(() => {
    if (!shop) return [];
    if (notifications.length > 0) {
      return notifications.slice(0, 30).map((n) => ({
        id: n.id,
        label: `${n.title}${n.message ? ` — ${n.message}` : ''}`,
        title: n.title,
        message: n.message,
        templateCode: n.templateCode,
        createdAt: n.createdAt,
        path: n.targetPath || `/dashboard/${shop.slug}/orders`,
        unread: n.unread,
      }));
    }
    return [];
  }, [notifications, shop]);

  const breadcrumbs = useMemo<BreadcrumbItem[]>(() => {
    if (!shop) return [];
    const items: BreadcrumbItem[] = [{ label: shop.name, path: `/dashboard/${shop.slug}` }];
    const segments = location.pathname.split('/').filter(Boolean);
    if (segments.length > 2) {
      const subpage = segments[2];
      const { primary, settings } = buildDashboardNavItems(
        shop.slug,
        currentRole,
        pendingOrdersCount
      );
      const matched = [...primary, ...settings].find((item) => item.path.endsWith(`/${subpage}`));
      if (matched) {
        items.push({ label: matched.label, path: matched.path });
      }
    } else {
      items.push({ label: 'Bàn làm việc', path: `/dashboard/${shop.slug}` });
    }
    return items;
  }, [currentRole, location.pathname, pendingOrdersCount, shop]);

  if (authLoading) {
    return (
      <div className="min-h-screen bg-canvas flex items-center justify-center">
        <LoadingState message="Đang tải không gian quản trị cửa hàng..." />
      </div>
    );
  }

  if (!shop) {
    return <Navigate to="/dashboard/select-shop" replace />;
  }

  const handleSelectShop = (shopId: string) => {
    const targetShop = mappedShops.find((s) => s.id === shopId || s.slug === shopId);
    if (!targetShop) return;
    switchShop(targetShop.slug);
    setIsMobileSidebarOpen(false);
    navigate(`/dashboard/${targetShop.slug}`);
  };

  const showPlanBanner =
    shop.status === 'SUSPENDED' ||
    (quota &&
      (quota.status === 'GRACE_PERIOD' ||
        quota.status === 'RESTRICTED' ||
        quota.status === 'SUSPENDED' ||
        (quota.status as string) === 'CANCELLED'));

  return (
    <div className="dashboard-shell min-h-screen bg-canvas text-ink flex antialiased selection:bg-primary-soft selection:text-ink">
      {/* Desktop Sticky Sidebar */}
      <aside
        className={cn(
          'hidden md:block sticky top-0 h-screen border-r border-border-default shrink-0 transition-[width] duration-200 ease-in-out z-30',
          isCollapsed ? 'w-16' : 'w-64'
        )}
      >
        <DashboardSidebar
          shop={shop}
          shops={mappedShops}
          currentRole={currentRole}
          quota={quota}
          pendingOrdersCount={pendingOrdersCount}
          unreadInboxCount={unreadInboxCount}
          isCollapsed={isCollapsed}
          onToggleCollapse={toggleCollapse}
          onSelectShop={handleSelectShop}
          onOpenCreateShop={() => setIsCreateOpen(true)}
        />
      </aside>

      {/* Mobile Native Top-Layer Sidebar Drawer */}
      <Drawer
        isOpen={isMobileSidebarOpen}
        onClose={() => setIsMobileSidebarOpen(false)}
        side="left"
        size="sm"
        className="p-0"
      >
        <div className="-mx-5 -my-5 h-[calc(100%+2.5rem)]">
          <DashboardSidebar
            shop={shop}
            shops={mappedShops}
            currentRole={currentRole}
            quota={quota}
            pendingOrdersCount={pendingOrdersCount}
            unreadInboxCount={unreadInboxCount}
            isCollapsed={false}
            showCollapseControl={false}
            onSelectShop={handleSelectShop}
            onOpenCreateShop={() => {
              setIsMobileSidebarOpen(false);
              setIsCreateOpen(true);
            }}
            onNavigateItem={() => setIsMobileSidebarOpen(false)}
          />
        </div>
      </Drawer>

      {/* Main Operational Workspace */}
      <div className="flex-1 flex flex-col min-w-0">
        <DashboardTopBar
          shop={shop}
          user={user}
          currentRole={currentRole}
          breadcrumbs={breadcrumbs}
          alerts={liveAlerts}
          unreadCount={unreadCount}
          onAlertClick={(alert) => {
            if (alert.unread) {
              setNotifications((prev) =>
                prev.map((n) => (n.id === alert.id ? { ...n, unread: false } : n))
              );
              setUnreadCount((c) => Math.max(0, c - 1));
              reportingApi.markNotificationRead(shop.id, alert.id).catch(() => {});
            }
          }}
          onMarkAllRead={() => {
            setNotifications((prev) => prev.map((n) => ({ ...n, unread: false })));
            setUnreadCount(0);
            reportingApi.markAllNotificationsRead(shop.id).catch(() => {});
          }}
          onOpenMobileSidebar={() => setIsMobileSidebarOpen(true)}
          onOpenQuickLookup={() => setIsQuickLookupOpen(true)}
          onLogout={() => logout().then(() => navigate('/login'))}
        />

        {showPlanBanner && (
          <div
            role="status"
            className="bg-status-warning-soft border-b border-status-warning-border px-4 sm:px-6 py-2 text-xs text-status-warning-text flex items-center gap-2"
          >
            <AlertTriangle className="w-4 h-4 text-status-warning shrink-0" />
            <span>
              {shop.status === 'SUSPENDED'
                ? 'Cửa hàng đang bị tạm khóa (SUSPENDED): tạm ngừng tạo đơn/sản phẩm mới, nhưng toàn bộ quyền đọc, trả đồ và hoàn cọc cho khách vẫn hoạt động bình thường.'
                : `Gói thuê bao đang ở trạng thái ${quota?.status || 'HẠN CHẾ'}: tạm khóa tạo đơn/sản phẩm mới, nhưng toàn bộ quyền giao nhận, QC, đối soát và hoàn cọc đơn cũ vẫn hoạt động bình thường.`}
            </span>
          </div>
        )}

        <main className="flex-1 p-4 sm:p-6 lg:p-8 max-w-[1440px] w-full mx-auto">
          <Outlet context={{ shop, currentRole }} />
        </main>
      </div>

      <QuickLookupDialog
        isOpen={isQuickLookupOpen}
        onClose={() => setIsQuickLookupOpen(false)}
        shop={shop}
        currentRole={currentRole}
      />

      <CreateShopDialog
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        onSuccess={async (created) => {
          setIsCreateOpen(false);
          await refreshShops();
          navigate(`/dashboard/${created.slug}`);
        }}
      />
    </div>
  );
};
