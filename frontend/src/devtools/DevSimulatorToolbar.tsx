import React, { useEffect, useState } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ChevronDown,
  LayoutDashboard,
  Palette,
  RotateCcw,
  Shield,
  Store,
  Wrench,
  X,
} from 'lucide-react';
import { useAuth } from '@/features/auth/context/AuthContext';
import type { UserRole as DomainRole } from '@/shared/model/domain';
import { ConfirmDialog, Select } from '@/shared/ui';
import { demoStore } from './demo-store';

/**
 * Isolated developer/demo toolbar mounted only when `import.meta.env.DEV` or
 * `VITE_ENABLE_DEV_TOOLS === 'true'`. Keeps Role/Shop switching and Demo Reset
 * completely out of production navigation bars.
 */
export const DevSimulatorToolbar: React.FC = () => {
  const navigate = useNavigate();
  const { setDemoRole, switchShop } = useAuth();
  const [storeState, setStoreState] = useState(() => demoStore.getState());
  const [isExpanded, setIsExpanded] = useState(false);
  const [isResetDialogOpen, setIsResetDialogOpen] = useState(false);

  useEffect(() => {
    const handleUpdate = () => setStoreState({ ...demoStore.getState() });
    window.addEventListener('dipxinh_store_updated', handleUpdate);
    return () => window.removeEventListener('dipxinh_store_updated', handleUpdate);
  }, []);

  const currentShop = demoStore.getCurrentShop();

  const handleRoleChange = (role: DomainRole) => {
    demoStore.setRole(role);
    const authRole =
      role === 'PLATFORM_ADMIN'
        ? 'ROLE_PLATFORM_ADMIN'
        : role === 'SHOP_STAFF'
          ? 'ROLE_SHOP_STAFF'
          : role === 'CUSTOMER'
            ? 'ROLE_CUSTOMER'
            : 'ROLE_SHOP_OWNER';
    setDemoRole(authRole, currentShop.slug);
  };

  const handleShopChange = (shopId: string) => {
    demoStore.setShop(shopId);
    const targetShop = storeState.shops.find((s) => s.id === shopId);
    if (targetShop) {
      switchShop(targetShop.slug);
    }
  };

  return (
    <>
      <div className="fixed bottom-4 left-4 z-40 font-sans">
        {!isExpanded ? (
          <button
            type="button"
            onClick={() => setIsExpanded(true)}
            aria-label="Mở thanh công cụ giả lập Dev"
            className="inline-flex items-center gap-2 h-9 px-3 rounded-full bg-ink text-surface border border-border-strong/30 shadow-popover text-xs font-medium hover:opacity-95 transition-opacity cursor-pointer"
          >
            <Wrench className="w-3.5 h-3.5 text-accent" />
            <span className="font-mono text-[11px] font-semibold">DEV</span>
            <span className="text-surface/70 hidden sm:inline">· {storeState.currentRole}</span>
            <ChevronDown className="w-3.5 h-3.5 rotate-180 text-surface/70" />
          </button>
        ) : (
          <div className="w-76 max-w-[calc(100vw-2rem)] rounded-xl bg-surface border border-border-default shadow-drawer p-3.5 space-y-3 dx-scale-in">
            <div className="flex items-center justify-between gap-2 pb-2 border-b border-border-subtle">
              <div className="flex items-center gap-2">
                <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-ink text-surface font-mono text-[10px] font-semibold">
                  DEV
                </span>
                <span className="text-xs font-semibold text-ink">Sandbox Simulator</span>
              </div>
              <button
                type="button"
                onClick={() => setIsExpanded(false)}
                aria-label="Thu gọn thanh Dev"
                className="p-1 rounded text-ink-muted hover:text-ink hover:bg-surface-subtle cursor-pointer"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </div>

            <div className="space-y-2.5">
              <div className="space-y-1">
                <label className="text-[11px] font-medium text-ink-muted block">
                  Vai trò mô phỏng
                </label>
                <Select
                  sizeVariant="sm"
                  value={storeState.currentRole}
                  onChange={(e) => handleRoleChange(e.target.value as DomainRole)}
                  options={[
                    { value: 'SHOP_OWNER', label: 'Chủ cửa hàng (Owner)' },
                    { value: 'SHOP_MANAGER', label: 'Quản lý (Manager)' },
                    { value: 'SHOP_STAFF', label: 'Nhân viên (Staff)' },
                    { value: 'CUSTOMER', label: 'Khách hàng (Customer)' },
                    { value: 'PLATFORM_ADMIN', label: 'Quản trị sàn (Admin)' },
                  ]}
                />
              </div>

              <div className="space-y-1">
                <label className="text-[11px] font-medium text-ink-muted block">
                  Cửa hàng hiện tại
                </label>
                <Select
                  sizeVariant="sm"
                  value={currentShop.id}
                  onChange={(e) => handleShopChange(e.target.value)}
                  options={storeState.shops.map((s) => ({
                    value: s.id,
                    label: `${s.name} (${s.plan})`,
                  }))}
                />
              </div>
            </div>

            <div className="grid grid-cols-2 gap-1.5 pt-1 border-t border-border-subtle text-[11px]">
              <Link
                to={`/dashboard/${currentShop.slug}`}
                onClick={() => setIsExpanded(false)}
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-subtle hover:bg-surface-hover text-ink font-medium"
              >
                <LayoutDashboard className="w-3.5 h-3.5 text-primary" />
                Dashboard
              </Link>
              <Link
                to={`/shop/${currentShop.slug}`}
                onClick={() => setIsExpanded(false)}
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-subtle hover:bg-surface-hover text-ink font-medium"
              >
                <Store className="w-3.5 h-3.5 text-primary" />
                Storefront
              </Link>
              <Link
                to="/showcase"
                onClick={() => setIsExpanded(false)}
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-subtle hover:bg-surface-hover text-ink font-medium"
              >
                <Palette className="w-3.5 h-3.5 text-primary" />
                UI Showcase
              </Link>
              <button
                type="button"
                onClick={() => {
                  handleRoleChange('PLATFORM_ADMIN');
                  setIsExpanded(false);
                  navigate('/platform');
                }}
                className="flex items-center gap-1.5 px-2.5 py-1.5 rounded-lg bg-surface-subtle hover:bg-surface-hover text-ink font-medium cursor-pointer text-left"
              >
                <Shield className="w-3.5 h-3.5 text-primary" />
                Platform
              </button>
            </div>

            <button
              type="button"
              onClick={() => setIsResetDialogOpen(true)}
              className="w-full flex items-center justify-center gap-1.5 h-8 rounded-lg border border-border-default text-[11px] font-medium text-ink-muted hover:text-status-danger-text hover:border-status-danger-border hover:bg-status-danger-soft transition-colors cursor-pointer"
            >
              <RotateCcw className="w-3 h-3" />
              Đặt lại dữ liệu demo ban đầu
            </button>
          </div>
        )}
      </div>

      <ConfirmDialog
        isOpen={isResetDialogOpen}
        onClose={() => setIsResetDialogOpen(false)}
        onConfirm={() => {
          demoStore.resetToDefault();
          setIsResetDialogOpen(false);
        }}
        variant="warning"
        title="Đặt lại dữ liệu mẫu?"
        description="Toàn bộ thay đổi cục bộ trong phiên demo (đơn thuê, sản phẩm, cấu hình shop) sẽ quay về trạng thái mặc định."
        confirmLabel="Đặt Lại Ngay"
      />
    </>
  );
};
