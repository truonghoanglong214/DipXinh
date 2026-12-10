import React, { useEffect, useMemo, useState } from 'react';
import { Outlet, useLocation, useNavigate, useParams } from 'react-router-dom';
import { AlertTriangle } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { shopApi, type SubscriptionQuotaSummary } from '@/domains/tenant';
import { demoStore } from '@/devtools/demo-store';
import { CreateShopDialog } from '@/features/dashboard/customers-staff/CreateShopDialog';
import type { Shop } from '@/shared/model/domain';
import { Drawer } from '@/shared/ui';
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
  const { user, logout, switchShop } = useAuth();

  const [storeState, setStoreState] = useState(() => demoStore.getState());
  const [isMobileSidebarOpen, setIsMobileSidebarOpen] = useState(false);
  const [isQuickLookupOpen, setIsQuickLookupOpen] = useState(false);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [quota, setQuota] = useState<SubscriptionQuotaSummary | null>(null);
  const [isCollapsed, setIsCollapsed] = useState<boolean>(() => {
    try {
      return window.localStorage.getItem(SIDEBAR_STORAGE_KEY) === 'true';
    } catch {
      return false;
    }
  });

  useEffect(() => {
    const handleUpdate = () => setStoreState({ ...demoStore.getState() });
    window.addEventListener('dipxinh_store_updated', handleUpdate);
    return () => window.removeEventListener('dipxinh_store_updated', handleUpdate);
  }, []);

  // Global Cmd+K / Ctrl+K shortcut for Command & QR Quick Lookup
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

  const shop: Shop =
    storeState.shops.find((s) => s.slug === shopSlug) ||
    storeState.shops[0] ||
    demoStore.getCurrentShop();

  const currentRole = storeState.currentRole;

  useEffect(() => {
    let active = true;
    shopApi
      .getSubscriptionQuota(shop.slug)
      .then((summary) => {
        if (active) setQuota(summary);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [shop.slug, storeState.rentalUnits.length, storeState.staffMembers.length]);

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

  const pendingOrdersCount = useMemo(
    () =>
      storeState.orders.filter(
        (o) => o.shopId === shop.id && (o.status === 'PENDING_REVIEW' || o.status === 'HELD')
      ).length,
    [shop.id, storeState.orders]
  );

  const liveAlerts = useMemo<DashboardAlertSummary[]>(() => {
    const list: DashboardAlertSummary[] = [];
    if (pendingOrdersCount > 0) {
      list.push({
        id: 'pending-orders',
        label: `${pendingOrdersCount} đơn thuê đang chờ duyệt / đối soát cọc`,
        path: `/dashboard/${shop.slug}/orders`,
      });
    }

    const shopProductIds = new Set(
      storeState.products.filter((p) => p.shopId === shop.id).map((p) => p.id)
    );
    const washingCount = storeState.rentalUnits.filter(
      (u) =>
        shopProductIds.has(u.productId) &&
        (u.physicalStatus === 'WASHING' || u.physicalStatus === 'MAINTENANCE')
    ).length;
    if (washingCount > 0) {
      list.push({
        id: 'readiness-units',
        label: `${washingCount} mã QR đang chờ giặt hấp / bảo dưỡng`,
        path: `/dashboard/${shop.slug}/inventory`,
      });
    }

    const fittingsCount = storeState.fittings.filter(
      (f) => f.shopId === shop.id && f.status === 'SCHEDULED'
    ).length;
    if (fittingsCount > 0) {
      list.push({
        id: 'scheduled-fittings',
        label: `${fittingsCount} lịch hẹn thử đồ sắp tới tại showroom`,
        path: `/dashboard/${shop.slug}/schedule`,
      });
    }

    return list;
  }, [
    pendingOrdersCount,
    shop.id,
    shop.slug,
    storeState.fittings,
    storeState.products,
    storeState.rentalUnits,
  ]);

  const breadcrumbs = useMemo<BreadcrumbItem[]>(() => {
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
  }, [currentRole, location.pathname, pendingOrdersCount, shop.name, shop.slug]);

  const handleSelectShop = (shopId: string) => {
    const targetShop = storeState.shops.find((s) => s.id === shopId || s.slug === shopId);
    if (!targetShop) return;
    demoStore.setShop(targetShop.id);
    switchShop(targetShop.slug);
    setIsMobileSidebarOpen(false);
    navigate(`/dashboard/${targetShop.slug}`);
  };

  const showPlanBanner =
    quota &&
    (quota.status === 'GRACE_PERIOD' ||
      quota.status === 'RESTRICTED' ||
      quota.status === 'SUSPENDED');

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
          shops={storeState.shops}
          currentRole={currentRole}
          quota={quota}
          pendingOrdersCount={pendingOrdersCount}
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
            shops={storeState.shops}
            currentRole={currentRole}
            quota={quota}
            pendingOrdersCount={pendingOrdersCount}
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
              Gói thuê bao đang ở trạng thái <strong>{quota.status}</strong>: tạm khóa tạo đơn/sản phẩm mới, nhưng toàn bộ quyền giao nhận, QC, đối soát và hoàn cọc đơn cũ vẫn hoạt động bình thường.
            </span>
          </div>
        )}

        <main className="flex-1 p-4 sm:p-6 lg:p-8 max-w-[1440px] w-full mx-auto">
          <Outlet context={{ shop }} />
        </main>
      </div>

      <QuickLookupDialog
        isOpen={isQuickLookupOpen}
        onClose={() => setIsQuickLookupOpen(false)}
        shop={shop}
      />

      <CreateShopDialog
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        onSuccess={(created) => {
          setIsCreateOpen(false);
          navigate(`/dashboard/${created.slug}`);
        }}
      />
    </div>
  );
};
