import { useState, type FC } from 'react';
import { Link, NavLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Calendar,
  LayoutDashboard,
  LogIn,
  LogOut,
  Menu,
  Sparkles,
  Store,
} from 'lucide-react';
import type { Shop, UserRole } from '@/shared/model/domain';
import { useAuth } from '@/features/auth/context/AuthContext';
import { Button, Drawer } from '@/shared/ui';

export interface AppHeaderProps {
  currentShop: Shop;
  /** Optional legacy props preserved for caller compatibility during migration. */
  shops?: Shop[];
  onSelectShop?: (shopId: string) => void;
  currentRole?: UserRole;
  onSelectRole?: (role: UserRole) => void;
  onOpenCreateShop?: () => void;
  onResetData?: () => void;
}

export const AppHeader: FC<AppHeaderProps> = ({ currentShop }) => {
  const navigate = useNavigate();
  const location = useLocation();
  const { user, isAuthenticated, logout } = useAuth();
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);

  const navLinkClass = (active: boolean) =>
    `relative flex h-full items-center text-sm transition-colors after:absolute after:inset-x-0 after:bottom-0 after:h-[2px] after:origin-left after:bg-primary after:transition-transform ${
      active
        ? 'font-semibold text-ink after:scale-x-100'
        : 'text-ink-muted after:scale-x-0 hover:text-ink hover:after:scale-x-100'
    }`;

  return (
    <>
      <header className="sticky top-0 z-40 border-b border-border-default bg-canvas/95 backdrop-blur-md">
        <div className="mx-auto flex h-16 max-w-7xl items-center justify-between gap-4 px-4 sm:px-6">
          {/* Brand Logo */}
          <Link
            to="/"
            className="group flex shrink-0 items-center gap-2.5 text-left sm:gap-3"
            aria-label="Về trang chủ DịpXinh"
          >
            <span className="flex h-9 w-9 shrink-0 items-center justify-center sm:h-10 sm:w-10">
              <img
                src="/brand/dipxinh-mark.png"
                alt="DịpXinh Atelier"
                className="h-full w-full object-contain transition-transform duration-300 group-hover:-rotate-2 group-hover:scale-105"
              />
            </span>
            <span className="min-w-0">
              <span className="block font-display text-[1.55rem] font-medium italic leading-none tracking-[-0.025em] text-ink transition-colors group-hover:text-primary sm:text-[1.75rem]">
                DịpXinh
              </span>
              <span className="mt-0.5 block whitespace-nowrap text-[8px] font-semibold uppercase tracking-[0.2em] text-accent">
                Atelier Operations
              </span>
            </span>
          </Link>

          {/* Desktop Navigation */}
          <nav
            className="hidden h-full items-center gap-6 lg:gap-8 md:flex"
            aria-label="Điều hướng chính"
          >
            <NavLink to="/" end className={({ isActive }) => navLinkClass(isActive)}>
              Trang Chủ
            </NavLink>

            <NavLink
              to={`/shop/${currentShop.slug}/catalog`}
              className={({ isActive }) =>
                navLinkClass(isActive || location.pathname.startsWith('/shop'))
              }
            >
              <span className="flex items-center gap-1.5">
                <Store className="w-3.5 h-3.5 text-primary" />
                Demo Storefront
              </span>
            </NavLink>

            <NavLink
              to={`/dashboard/${currentShop.slug}`}
              className={({ isActive }) =>
                navLinkClass(isActive || location.pathname.startsWith('/dashboard'))
              }
            >
              <span className="flex items-center gap-1.5">
                <LayoutDashboard className="w-3.5 h-3.5 text-primary" />
                Quản Trị Shop
              </span>
            </NavLink>

            <NavLink
              to={`/dashboard/${currentShop.slug}/availability`}
              className={({ isActive }) => navLinkClass(isActive)}
            >
              <span className="flex items-center gap-1.5">
                <Calendar className="w-3.5 h-3.5 text-primary" />
                Lịch Trống QR
              </span>
            </NavLink>

            <a
              href="/#gsap-showcase"
              className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full bg-primary-soft border border-primary-border text-xs font-semibold text-primary hover:bg-primary-soft/80 transition-colors"
            >
              <Sparkles className="w-3.5 h-3.5 text-accent" />
              Showroom Mẫu
            </a>
          </nav>

          {/* Right Actions + Mobile Drawer Trigger */}
          <div className="flex items-center gap-2 sm:gap-2.5">
            {isAuthenticated ? (
              <div className="hidden sm:flex items-center gap-2">
                <span className="text-xs font-medium text-ink max-w-[140px] truncate">
                  {user?.displayName}
                </span>
                <Button
                  variant="ghost"
                  size="sm"
                  onClick={() => logout().then(() => navigate('/login'))}
                  leftIcon={<LogOut className="w-3.5 h-3.5" />}
                >
                  Đăng xuất
                </Button>
              </div>
            ) : (
              <Link to="/login" className="hidden sm:inline-flex">
                <Button variant="outline" size="sm" leftIcon={<LogIn className="w-3.5 h-3.5" />}>
                  Đăng nhập
                </Button>
              </Link>
            )}

            <Link to={isAuthenticated ? `/dashboard/${currentShop.slug}` : '/register'}>
              <Button
                variant="primary"
                size="sm"
                leftIcon={<LayoutDashboard className="w-3.5 h-3.5" />}
              >
                {isAuthenticated ? 'Vào Quản Trị' : 'Dùng Thử 14 Ngày'}
              </Button>
            </Link>

            <Button
              variant="ghost"
              size="iconSm"
              className="md:hidden"
              aria-label="Mở menu điều hướng"
              onClick={() => setIsMobileMenuOpen(true)}
            >
              <Menu className="w-5 h-5" />
            </Button>
          </div>
        </div>
      </header>

      <Drawer
        isOpen={isMobileMenuOpen}
        onClose={() => setIsMobileMenuOpen(false)}
        side="right"
        size="sm"
        title="DịpXinh"
        description="Nền tảng vận hành bán & cho thuê trang phục"
      >
        <nav className="flex flex-col gap-1" aria-label="Điều hướng di động">
          <Link
            to="/"
            onClick={() => setIsMobileMenuOpen(false)}
            className="flex items-center gap-2.5 px-3 py-2.5 rounded-lg text-sm font-medium text-ink hover:bg-surface-subtle"
          >
            Trang Chủ
          </Link>
          <Link
            to={`/shop/${currentShop.slug}/catalog`}
            onClick={() => setIsMobileMenuOpen(false)}
            className="flex items-center gap-2.5 px-3 py-2.5 rounded-lg text-sm font-medium text-ink hover:bg-surface-subtle"
          >
            <Store className="w-4 h-4 text-primary" />
            Demo Storefront ({currentShop.name})
          </Link>
          <Link
            to={`/dashboard/${currentShop.slug}`}
            onClick={() => setIsMobileMenuOpen(false)}
            className="flex items-center gap-2.5 px-3 py-2.5 rounded-lg text-sm font-medium text-ink hover:bg-surface-subtle"
          >
            <LayoutDashboard className="w-4 h-4 text-primary" />
            Quản Trị Shop
          </Link>
          <Link
            to={`/dashboard/${currentShop.slug}/availability`}
            onClick={() => setIsMobileMenuOpen(false)}
            className="flex items-center gap-2.5 px-3 py-2.5 rounded-lg text-sm font-medium text-ink hover:bg-surface-subtle"
          >
            <Calendar className="w-4 h-4 text-primary" />
            Lịch Trống QR
          </Link>

          <div className="my-3 border-t border-border-default" />

          {isAuthenticated ? (
            <Button
              variant="outline"
              onClick={() => {
                setIsMobileMenuOpen(false);
                logout().then(() => navigate('/login'));
              }}
              leftIcon={<LogOut className="w-4 h-4" />}
              className="w-full justify-center"
            >
              Đăng xuất ({user?.displayName})
            </Button>
          ) : (
            <div className="flex flex-col gap-2">
              <Link to="/login" onClick={() => setIsMobileMenuOpen(false)}>
                <Button variant="outline" className="w-full" leftIcon={<LogIn className="w-4 h-4" />}>
                  Đăng nhập
                </Button>
              </Link>
              <Link to="/register" onClick={() => setIsMobileMenuOpen(false)}>
                <Button variant="primary" className="w-full">
                  Dùng thử miễn phí 14 ngày
                </Button>
              </Link>
            </div>
          )}
        </nav>
      </Drawer>
    </>
  );
};
