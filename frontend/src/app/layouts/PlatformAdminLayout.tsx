import React, { useState } from 'react';
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import { useAuth } from '@/domains/auth';
import { Button, LoadingState, ErrorState } from '@/shared/ui';
import {
  Server,
  Building2,
  Activity,
  Users,
  Layers,
  LifeBuoy,
  ChevronRight,
  Menu,
  X,
  ArrowLeft,
  ShieldCheck,
  LogOut,
} from 'lucide-react';

export interface PlatformAdminLayoutProps {
  simulateLoading?: boolean;
  simulateError?: boolean;
}

export const PlatformAdminLayout: React.FC<PlatformAdminLayoutProps> = ({
  simulateLoading = false,
  simulateError = false,
}) => {
  const location = useLocation();
  const navigate = useNavigate();
  const { user, shops, logout } = useAuth();
  const [isSidebarOpen, setIsSidebarOpen] = useState(false);
  const [isLoadingState] = useState(simulateLoading);
  const [isErrorState, setIsErrorState] = useState(simulateError);

  const currentRole = user?.role || 'ROLE_PLATFORM_ADMIN';
  const fallbackSlug = user?.currentShopSlug || shops[0]?.slug;

  const platformNavItems = [
    {
      label: 'Tổng Quan Nền Tảng',
      path: '/platform',
      icon: <Server className="w-4 h-4" />,
      exact: true,
      description: 'Chỉ số SaaS tổng thể & Sức khỏe hệ thống',
    },
    {
      label: 'Quản Lý Cửa Hàng (Tenants)',
      path: '/platform/shops',
      icon: <Building2 className="w-4 h-4" />,
      description: 'Khảo sát shop, Duyệt, Đình chỉ & Kích hoạt lại',
    },
    {
      label: 'Quản Lý Người Dùng',
      path: '/platform/users',
      icon: <Users className="w-4 h-4" />,
      description: 'Xác minh email, khóa/mở khóa & thu hồi phiên',
    },
    {
      label: 'Quản Lý Gói Dịch Vụ',
      path: '/platform/plans',
      icon: <Layers className="w-4 h-4" />,
      description: 'Tạo/sửa gói SaaS, hạn mức & bảng giá tháng',
    },
    {
      label: 'Hỗ trợ & Khiếu nại',
      path: '/platform/tickets',
      icon: <LifeBuoy className="w-4 h-4" />,
      description: 'Xử lý ticket từ các shop kèm AI Auto-Triage',
    },
    {
      label: 'Hệ Thống & Nhật Ký',
      path: '/platform/system',
      icon: <Activity className="w-4 h-4" />,
      description: 'Hàng đợi Email Outbox & Nhật ký Kiểm toán',
    },
  ];

  const pathSegments = location.pathname.split('/').filter(Boolean);
  const breadcrumbItems = [{ label: 'Nền tảng SaaS', path: '/platform' }];

  if (pathSegments.length > 1) {
    const subpage = pathSegments[1];
    const matched = platformNavItems.find((n) => n.path.endsWith(subpage));
    if (matched) {
      breadcrumbItems.push({ label: matched.label, path: matched.path });
    }
  }

  return (
    <div className="min-h-screen bg-canvas text-ink flex flex-col md:flex-row antialiased selection:bg-primary-soft selection:text-ink">
      {isSidebarOpen && (
        <div
          className="fixed inset-0 z-40 bg-ink/55 backdrop-blur-xs md:hidden dx-fade-in"
          onClick={() => setIsSidebarOpen(false)}
        />
      )}

      <aside
        className={`fixed md:sticky top-0 z-50 h-screen w-64 bg-surface text-ink border-r border-border-default flex flex-col justify-between transition-transform duration-200 ease-in-out shrink-0 ${
          isSidebarOpen ? 'translate-x-0' : '-translate-x-full md:translate-x-0'
        }`}
      >
        <div className="flex flex-col h-full overflow-y-auto">
          <div className="h-16 px-4 border-b border-border-default flex items-center justify-between shrink-0 bg-surface">
            <div className="flex items-center gap-2.5">
              <div className="w-8 h-8 rounded-lg bg-primary text-primary-foreground flex items-center justify-center font-bold text-xs shadow-card">
                DX
              </div>
              <div>
                <span className="font-semibold text-xs text-ink tracking-tight block">
                  DịpXinh Console
                </span>
                <span className="text-[9px] font-mono text-ink-muted uppercase tracking-widest block">
                  Platform Admin
                </span>
              </div>
            </div>

            <button
              type="button"
              onClick={() => setIsSidebarOpen(false)}
              className="md:hidden p-1 text-ink-muted hover:text-ink"
              aria-label="Đóng thanh điều hướng"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="p-3 mx-3 mt-3 rounded-xl border border-primary-border bg-primary-soft/50 text-[11px] text-ink-muted space-y-1">
            <div className="flex items-center gap-1.5 font-semibold text-primary">
              <ShieldCheck className="w-3.5 h-3.5 text-primary shrink-0" />
              <span>Platform Tenant Scope</span>
            </div>
            <p className="leading-relaxed">
              Khu vực vận hành trung tâm. Không mặc định đọc/ghi dữ liệu đơn thuê hoặc thông tin riêng tư của khách hàng.
            </p>
          </div>

          <nav aria-label="Điều hướng quản trị nền tảng" className="p-3 space-y-1 flex-1">
            {platformNavItems.map((item) => (
              <NavLink
                key={item.path}
                to={item.path}
                end={item.exact}
                onClick={() => setIsSidebarOpen(false)}
                className={({ isActive }) =>
                  `flex items-center gap-3 px-3 py-2.5 rounded-lg text-xs font-medium transition-colors ${
                    isActive
                      ? 'bg-primary text-primary-foreground font-semibold shadow-card'
                      : 'text-ink-muted hover:text-ink hover:bg-surface-subtle'
                  }`
                }
              >
                <span className="shrink-0">{item.icon}</span>
                <span className="truncate">{item.label}</span>
              </NavLink>
            ))}
          </nav>

          <div className="p-3 border-t border-border-default bg-surface-subtle/50 space-y-2.5 shrink-0">
            <div className="px-2.5 py-2 rounded-lg border border-status-success-border bg-status-success-soft/60 text-[10px] text-status-success-text flex items-center justify-between">
              <span className="flex items-center gap-1.5 font-medium">
                <span className="w-1.5 h-1.5 rounded-full bg-status-success animate-pulse" />
                Hệ thống ổn định
              </span>
              <span className="font-mono font-semibold">v1.0</span>
            </div>

            <button
              type="button"
              onClick={() => navigate('/')}
              className="w-full flex items-center justify-between px-3 py-2 rounded-lg border border-border-default bg-surface hover:bg-surface-subtle text-xs font-medium text-ink transition-colors cursor-pointer"
            >
              <span className="flex items-center gap-2">
                <ArrowLeft className="w-3.5 h-3.5 text-ink-muted" />
                <span>Về Trang Chủ</span>
              </span>
              <span className="text-[10px] text-ink-muted">Trang chủ</span>
            </button>
          </div>
        </div>
      </aside>

      <div className="flex-1 flex flex-col min-w-0">
        <header className="sticky top-0 z-30 h-16 bg-surface/95 backdrop-blur-md border-b border-border-default px-4 sm:px-6 lg:px-8 flex items-center justify-between gap-4 shadow-2xs">
          <div className="flex items-center gap-3 min-w-0">
            <button
              type="button"
              onClick={() => setIsSidebarOpen(true)}
              className="md:hidden p-2 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-subtle"
              aria-label="Mở menu quản trị"
            >
              <Menu className="w-5 h-5" />
            </button>

            <nav aria-label="Đường dẫn phân cấp nền tảng" className="hidden sm:flex items-center gap-1.5 text-xs text-ink-muted">
              {breadcrumbItems.map((b, i) => (
                <React.Fragment key={`${b.path}-${i}`}>
                  {i > 0 && <ChevronRight className="w-3.5 h-3.5 text-ink-subtle" />}
                  <span
                    className={
                      i === breadcrumbItems.length - 1
                        ? 'font-semibold text-ink'
                        : 'hover:text-ink cursor-pointer'
                    }
                    onClick={() => navigate(b.path)}
                  >
                    {b.label}
                  </span>
                </React.Fragment>
              ))}
            </nav>
          </div>

          <div className="flex items-center gap-2.5">
            <div className="flex items-center gap-2 px-3 py-1 rounded-full bg-primary-soft border border-primary-border text-primary text-xs font-semibold">
              <span className="w-2 h-2 rounded-full bg-primary" />
              <span>{user?.displayName || (currentRole === 'ROLE_PLATFORM_ADMIN' ? 'Admin Sàn' : currentRole)}</span>
            </div>

            <Button
              variant="ghost"
              size="sm"
              leftIcon={<LogOut className="w-3.5 h-3.5" />}
              onClick={() => logout().then(() => navigate('/login'))}
            >
              <span className="hidden sm:inline">Đăng xuất</span>
            </Button>
          </div>
        </header>

        <main className="p-4 sm:p-6 lg:p-8 flex-1">
          {isLoadingState ? (
            <div className="py-16">
              <LoadingState message="Đang tải dữ liệu vận hành nền tảng SaaS..." size="lg" />
            </div>
          ) : isErrorState ? (
            <div className="max-w-2xl mx-auto py-12">
              <ErrorState
                title="Sự Cố Kết Nối Dịch Vụ Nền Tảng (Platform Service Failure)"
                message="Không thể đồng bộ danh sách tenant và hàng đợi outbox từ máy chủ Backend. Vui lòng kiểm tra lại dịch vụ Spring Boot."
                onRetry={() => setIsErrorState(false)}
              />
            </div>
          ) : (
            <Outlet />
          )}
        </main>
      </div>
    </div>
  );
};
