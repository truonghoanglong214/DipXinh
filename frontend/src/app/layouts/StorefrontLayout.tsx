import React, { useEffect, useState } from 'react';
import { NavLink, Outlet, useNavigate, useParams } from 'react-router-dom';
import {
  Calendar,
  ChevronRight,
  ClipboardList,
  LayoutDashboard,
  Loader2,
  LogIn,
  LogOut,
  Menu,
  Palette,
  Phone,
  Search,
  ShoppingBag,
  Sparkles,
  Store,
  User,
} from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { RENTAL_CART_UPDATED_EVENT, rentalCartStore } from '@/domains/rental';
import { SALE_CART_UPDATED_EVENT, saleCartStore } from '@/domains/sales';
import { mapBackendShopToShop, shopApi, type Shop } from '@/domains/tenant';
import { RentalCartDrawer } from '@/features/storefront/cart-rental/RentalCartDrawer';
import { SaleCartDrawer } from '@/features/storefront/cart-sales/SaleCartDrawer';
import { StorefrontChatWidget } from '@/features/storefront/chat/StorefrontChatWidget';
import { Button, Drawer, Input, TenantThemeScope } from '@/shared/ui';

export const StorefrontLayout: React.FC = () => {
  const { slug } = useParams<{ slug: string }>();
  const navigate = useNavigate();
  const { isAuthenticated, user, shops, logout } = useAuth();
  const [shop, setShop] = useState<Shop | null>(null);
  const [isMobileMenuOpen, setIsMobileMenuOpen] = useState(false);
  const [isCartOpen, setIsCartOpen] = useState(false);
  const [isRentalCartOpen, setIsRentalCartOpen] = useState(false);
  const [cartCount, setCartCount] = useState(0);
  const [rentalCartCount, setRentalCartCount] = useState(0);
  const [searchQuery, setSearchQuery] = useState('');
  const [isLoadingShop, setIsLoadingShop] = useState(true);

  useEffect(() => {
    if (!slug) {
      setShop(null);
      setIsLoadingShop(false);
      return;
    }
    let active = true;
    setIsLoadingShop(true);
    shopApi
      .getBySlug(slug)
      .then((bShop) => {
        if (active) {
          setShop(bShop ? mapBackendShopToShop(bShop) : null);
        }
      })
      .catch(() => {
        if (active) setShop(null);
      })
      .finally(() => {
        if (active) setIsLoadingShop(false);
      });
    return () => {
      active = false;
    };
  }, [slug]);

  const activeSlug = shop?.slug || '';

  useEffect(() => {
    if (!activeSlug) return;
    setCartCount(saleCartStore.getCount(activeSlug));
    setRentalCartCount(rentalCartStore.getCount(activeSlug));
    const handleCartUpdate = (e: Event) => {
      const detail = (e as CustomEvent<{ shopSlug?: string }>).detail;
      if (!detail?.shopSlug || detail.shopSlug === activeSlug) {
        setCartCount(saleCartStore.getCount(activeSlug));
      }
    };
    const handleRentalCartUpdate = (e: Event) => {
      const detail = (e as CustomEvent<{ shopSlug?: string }>).detail;
      if (!detail?.shopSlug || detail.shopSlug === activeSlug) {
        setRentalCartCount(rentalCartStore.getCount(activeSlug));
      }
    };
    window.addEventListener(SALE_CART_UPDATED_EVENT, handleCartUpdate);
    window.addEventListener(RENTAL_CART_UPDATED_EVENT, handleRentalCartUpdate);
    return () => {
      window.removeEventListener(SALE_CART_UPDATED_EVENT, handleCartUpdate);
      window.removeEventListener(RENTAL_CART_UPDATED_EVENT, handleRentalCartUpdate);
    };
  }, [activeSlug]);

  if (isLoadingShop) {
    return (
      <div className="min-h-screen bg-canvas text-ink flex flex-col items-center justify-center p-6 text-center font-sans">
        <Loader2 className="w-8 h-8 animate-spin text-primary mb-3" />
        <p className="text-xs text-ink-muted">Đang tải thông tin cửa hàng...</p>
      </div>
    );
  }

  if (!shop) {
    return (
      <div className="min-h-screen bg-canvas text-ink flex flex-col items-center justify-center p-6 text-center font-sans">
        <div className="w-16 h-16 rounded-2xl bg-surface-subtle border border-border-default flex items-center justify-center mb-4 text-primary">
          <Store className="w-8 h-8" />
        </div>
        <span className="inline-flex items-center px-3 py-1 rounded-full bg-surface border border-border-default text-xs font-semibold text-ink-muted mb-3">
          404 · Không tìm thấy cửa hàng
        </span>
        <h1 className="text-2xl font-bold text-ink mb-2">
          Không tìm thấy thương hiệu hoặc cửa hàng
        </h1>
        <p className="text-xs text-ink-muted max-w-md mb-6 leading-relaxed">
          Đường dẫn <code className="px-1.5 py-0.5 rounded bg-surface-subtle font-mono">/shop/{slug}</code> không tồn tại hoặc đang tạm ngưng hoạt động.
        </p>
        <div className="flex flex-wrap items-center justify-center gap-3">
          <NavLink to="/">
            <Button variant="primary" size="sm">
              Trang chủ DịpXinh
            </Button>
          </NavLink>
        </div>
      </div>
    );
  }

  const shopAccentColor = shop.accentColor || '#713F4B';
  const shopMembership = shops.find((s) => s.slug === shop.slug);
  const canManageShop = Boolean(user?.platformAdmin || shopMembership);
  const managerRoleLabel =
    shopMembership?.roleCode === 'OWNER'
      ? 'Chủ cửa hàng'
      : shopMembership?.roleCode === 'MANAGER'
        ? 'Quản lý'
        : shopMembership?.roleCode === 'STAFF'
          ? 'Nhân viên'
          : 'Quản trị nền tảng';

  const navItems = [
    { label: 'Khám phá', path: `/shop/${shop.slug}`, end: true },
    { label: 'Bộ sưu tập', path: `/shop/${shop.slug}/products`, end: false },
    { label: 'Hẹn thử đồ', path: `/shop/${shop.slug}/fitting`, end: false },
    { label: 'Giới thiệu', path: `/shop/${shop.slug}/about`, end: false },
  ];

  return (
    <TenantThemeScope accentColor={shopAccentColor}>
      <div className="min-h-screen bg-canvas text-ink flex flex-col font-sans selection:bg-primary-soft selection:text-primary w-full overflow-x-hidden">
        {canManageShop && (
          <div className="bg-ink text-white border-b border-white/10">
            <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 min-h-10 py-1.5 flex flex-wrap items-center justify-between gap-2 text-xs">
              <div className="flex items-center gap-2 min-w-0">
                <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-white/15 text-white font-semibold text-[11px] shrink-0">
                  {managerRoleLabel}
                </span>
                <span className="text-white/80 truncate">
                  Đang xem Storefront của <strong className="text-white font-semibold">{shop.name}</strong>
                </span>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <NavLink
                  to={`/dashboard/${shop.slug}/settings`}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-white/10 hover:bg-white/20 text-white font-medium transition-colors"
                >
                  <Palette className="w-3.5 h-3.5" />
                  <span className="hidden sm:inline">Chỉnh màu & Logo</span>
                  <span className="sm:hidden">Giao diện</span>
                </NavLink>
                <NavLink
                  to={`/dashboard/${shop.slug}`}
                  className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-white text-ink hover:bg-white/90 font-semibold transition-colors"
                >
                  <LayoutDashboard className="w-3.5 h-3.5" />
                  <span>Về Dashboard</span>
                </NavLink>
              </div>
            </div>
          </div>
        )}

        {shop.announcement && (
          <div className="bg-primary text-white text-xs font-medium text-center px-4 py-1.5">
            {shop.announcement}
          </div>
        )}

        {/* Compact Single-Row Boutique Header */}
        <header className="sticky top-0 z-40 h-16 bg-surface/95 backdrop-blur-md border-b border-border-default">
          <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 h-full flex items-center justify-between gap-3">
            {/* Brand + Mobile Trigger */}
            <div className="flex items-center gap-2.5 shrink-0 min-w-0">
              <button
                type="button"
                onClick={() => setIsMobileMenuOpen(true)}
                className="lg:hidden p-2 rounded-lg text-ink-muted hover:text-ink hover:bg-surface-subtle cursor-pointer shrink-0"
                aria-label="Mở menu cửa hàng"
              >
                <Menu className="w-5 h-5" />
              </button>

              <NavLink
                to={`/shop/${shop.slug}`}
                className="flex items-center gap-2.5 text-left group min-w-0"
              >
                {shop.logoUrl ? (
                  <img
                    src={shop.logoUrl}
                    alt={shop.name}
                    className="w-9 h-9 rounded-xl object-cover shrink-0 border border-border-default shadow-card"
                  />
                ) : (
                  <div
                    className="w-9 h-9 rounded-xl flex items-center justify-center text-white font-bold text-sm shrink-0 shadow-card"
                    style={{ backgroundColor: shopAccentColor }}
                  >
                    {shop.name.charAt(0)}
                  </div>
                )}
                <div className="min-w-0 max-w-[150px] sm:max-w-[200px]">
                  <span className="font-display text-base sm:text-lg font-bold text-ink leading-none group-hover:text-primary transition-colors block truncate">
                    {shop.name}
                  </span>
                  <span className="text-[10px] font-semibold uppercase tracking-[0.12em] text-ink-muted block mt-0.5 truncate whitespace-nowrap">
                    {shop.tagline || 'Atelier Rental & Boutique'}
                  </span>
                </div>
              </NavLink>
            </div>

            {/* Inline Desktop Navigation */}
            <nav aria-label="Điều hướng cửa hàng" className="hidden lg:flex items-center gap-0.5 shrink-0">
              {navItems.map((item) => (
                <NavLink
                  key={item.path}
                  to={item.path}
                  end={item.end}
                  className={({ isActive }) =>
                    `px-3 py-2 rounded-lg text-xs font-medium whitespace-nowrap transition-colors ${
                      isActive
                        ? 'bg-primary-soft text-primary font-semibold'
                        : 'text-ink-muted hover:text-ink hover:bg-surface-subtle'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              ))}
            </nav>

            {/* Search & Customer Actions */}
            <div className="flex items-center gap-1.5 sm:gap-2 shrink-0">
              <form
                onSubmit={(e) => {
                  e.preventDefault();
                  const q = searchQuery.trim();
                  navigate(
                    q
                      ? `/shop/${shop.slug}/products?q=${encodeURIComponent(q)}`
                      : `/shop/${shop.slug}/products`
                  );
                }}
                className="hidden xl:block w-48"
                role="search"
              >
                <Input
                  sizeVariant="sm"
                  placeholder="Tìm áo dài, đầm..."
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                  leftIcon={<Search className="w-3.5 h-3.5" />}
                  aria-label="Tìm kiếm trang phục"
                />
              </form>

              <NavLink
                to={`/shop/${shop.slug}/products`}
                className="hidden sm:inline-flex xl:hidden"
                aria-label="Tìm kiếm trang phục"
                title="Tìm kiếm trang phục"
              >
                <Button variant="ghost" size="sm">
                  <Search className="w-4 h-4" />
                </Button>
              </NavLink>

              <Button
                variant="outline"
                size="sm"
                leftIcon={<Calendar className="w-3.5 h-3.5" />}
                onClick={() => setIsRentalCartOpen(true)}
                aria-label={`Mở giỏ thuê (${rentalCartCount} bộ)`}
              >
                <span className="hidden sm:inline">Giỏ thuê</span>
                <span className="font-mono text-[11px] font-bold px-1.5 py-0.5 rounded-full bg-primary-soft text-primary tabular-nums">
                  {rentalCartCount}
                </span>
              </Button>

              <Button
                variant="outline"
                size="sm"
                leftIcon={<ShoppingBag className="w-3.5 h-3.5" />}
                onClick={() => setIsCartOpen(true)}
                aria-label={`Mở giỏ mua hàng (${cartCount} sản phẩm)`}
              >
                <span className="hidden sm:inline">Giỏ mua</span>
                <span className="font-mono text-[11px] font-bold px-1.5 py-0.5 rounded-full bg-primary-soft text-primary tabular-nums">
                  {cartCount}
                </span>
              </Button>

              {!isAuthenticated && (
                <NavLink
                  to={`/shop/${shop.slug}/track`}
                  className="hidden sm:inline-flex"
                >
                  <Button variant="outline" size="sm" leftIcon={<ClipboardList className="w-3.5 h-3.5" />}>
                    Tra cứu đơn
                  </Button>
                </NavLink>
              )}

              <NavLink to={`/shop/${shop.slug}/fitting`} className="hidden sm:inline-flex lg:hidden">
                <Button variant="primary" size="sm" leftIcon={<Calendar className="w-3.5 h-3.5" />}>
                  Hẹn thử đồ
                </Button>
              </NavLink>

              {isAuthenticated ? (
                <div className="hidden md:inline-flex items-center gap-1">
                  <NavLink to="/account/orders" title="Đơn hàng của tôi">
                    <Button variant="ghost" size="sm" leftIcon={<User className="w-3.5 h-3.5 shrink-0" />}>
                      <span className="max-w-[110px] truncate">{user?.displayName || 'Đơn của tôi'}</span>
                    </Button>
                  </NavLink>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => void logout()}
                    aria-label="Đăng xuất"
                    title="Đăng xuất"
                  >
                    <LogOut className="w-3.5 h-3.5" />
                  </Button>
                </div>
              ) : (
                <NavLink to="/login" className="hidden md:inline-flex">
                  <Button variant="ghost" size="sm" leftIcon={<LogIn className="w-3.5 h-3.5" />}>
                    Đăng nhập
                  </Button>
                </NavLink>
              )}
            </div>
          </div>
        </header>

        {/* Main Content */}
        <main className="flex-1 w-full pb-20 sm:pb-8">
          <Outlet context={{ shop }} />
        </main>

        {/* Footer */}
        <footer className="border-t border-border-default bg-surface-subtle text-ink-muted mt-auto">
          <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-10">
            <div className="grid grid-cols-1 md:grid-cols-3 gap-8">
              <div className="space-y-2.5">
                <span className="font-display text-lg font-bold text-ink block">{shop.name}</span>
                <p className="text-xs leading-relaxed max-w-sm">{shop.description}</p>
                <div className="text-xs space-y-1 pt-1">
                  <p>
                    <strong>Địa chỉ:</strong> {shop.address}
                  </p>
                  <p>
                    <strong>Hotline:</strong>{' '}
                    <a href={`tel:${shop.phone}`} className="text-primary hover:underline">
                      {shop.phone}
                    </a>
                  </p>
                </div>
              </div>

              <div className="space-y-2 text-xs">
                <span className="font-semibold text-ink uppercase tracking-wider text-[11px] block">
                  Quy trình & Cam kết
                </span>
                <ul className="space-y-1.5">
                  <li>Đặt cọc giữ chỗ 30% minh bạch theo ngày nhận – trả</li>
                  <li>Hấp sấy vệ sinh kỹ lưỡng trước mỗi lượt giao</li>
                  <li>Hoàn tiền cọc thế chân ngay 1 bước khi trả đồ</li>
                </ul>
              </div>

              <div className="space-y-2 text-xs">
                <span className="font-semibold text-ink uppercase tracking-wider text-[11px] block">
                  Nền tảng vận hành
                </span>
                <p className="text-[11px] leading-relaxed text-ink-subtle">
                  Cửa hàng vận hành trên hệ thống <strong>DịpXinh SaaS</strong> — quản lý lịch cho thuê theo số lượng, lịch hẹn thử đồ và bán hàng minh bạch.
                </p>
                <NavLink
                  to="/"
                  className="inline-flex items-center gap-1.5 text-xs font-medium text-primary hover:underline pt-1"
                >
                  <span>Về nền tảng DịpXinh</span>
                  <ChevronRight className="w-3.5 h-3.5" />
                </NavLink>
              </div>
            </div>
          </div>
        </footer>

        {/* Mobile Bottom Navigation Bar (< 640px with safe-area) */}
        <nav
          aria-label="Điều hướng di động"
          className="sm:hidden fixed bottom-0 left-0 right-0 z-40 bg-surface/95 backdrop-blur-md border-t border-border-default grid grid-cols-4 min-h-14 pb-[env(safe-area-inset-bottom)] shadow-lg"
        >
          <NavLink
            to={`/shop/${shop.slug}`}
            end
            className={({ isActive }) =>
              `flex flex-col items-center justify-center gap-0.5 py-2 text-[11px] font-medium ${
                isActive ? 'text-primary font-semibold' : 'text-ink-muted'
              }`
            }
          >
            <Store className="w-4 h-4" />
            <span>Khám phá</span>
          </NavLink>

          <NavLink
            to={`/shop/${shop.slug}/products`}
            className={({ isActive }) =>
              `flex flex-col items-center justify-center gap-0.5 py-2 text-[11px] font-medium ${
                isActive ? 'text-primary font-semibold' : 'text-ink-muted'
              }`
            }
          >
            <Sparkles className="w-4 h-4" />
            <span>Sản phẩm</span>
          </NavLink>

          <NavLink
            to={`/shop/${shop.slug}/fitting`}
            className={({ isActive }) =>
              `flex flex-col items-center justify-center gap-0.5 py-2 text-[11px] font-medium ${
                isActive ? 'text-primary font-semibold' : 'text-ink-muted'
              }`
            }
          >
            <Calendar className="w-4 h-4" />
            <span>Thử đồ</span>
          </NavLink>

          <NavLink
            to={isAuthenticated ? '/account/orders' : `/shop/${shop.slug}/track`}
            className={({ isActive }) =>
              `flex flex-col items-center justify-center gap-0.5 py-2 text-[11px] font-medium ${
                isActive ? 'text-primary font-semibold' : 'text-ink-muted'
              }`
            }
          >
            <ClipboardList className="w-4 h-4" />
            <span>{isAuthenticated ? 'Đơn của tôi' : 'Tra cứu'}</span>
          </NavLink>
        </nav>

        {/* Native Mobile Menu Drawer */}
        <RentalCartDrawer
          shopSlug={shop.slug}
          shopName={shop.name}
          isOpen={isRentalCartOpen}
          onClose={() => setIsRentalCartOpen(false)}
        />
        <SaleCartDrawer
          shopSlug={shop.slug}
          shopName={shop.name}
          freeShippingThreshold={shop.freeShippingThreshold ?? null}
          isOpen={isCartOpen}
          onClose={() => setIsCartOpen(false)}
        />
        <StorefrontChatWidget shop={shop} />

        <Drawer
          isOpen={isMobileMenuOpen}
          onClose={() => setIsMobileMenuOpen(false)}
          side="left"
          size="sm"
          title={shop.name}
          description={shop.address}
        >
          <div className="space-y-4">
            <form
              onSubmit={(e) => {
                e.preventDefault();
                setIsMobileMenuOpen(false);
                const q = searchQuery.trim();
                navigate(
                  q
                    ? `/shop/${shop.slug}/products?q=${encodeURIComponent(q)}`
                    : `/shop/${shop.slug}/products`
                );
              }}
              role="search"
            >
              <Input
                placeholder="Tìm trang phục..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                leftIcon={<Search className="w-4 h-4" />}
              />
            </form>

            <nav className="space-y-1">
              {navItems.map((item) => (
                <NavLink
                  key={item.path}
                  to={item.path}
                  end={item.end}
                  onClick={() => setIsMobileMenuOpen(false)}
                  className={({ isActive }) =>
                    `block px-3 py-2.5 rounded-lg text-sm font-medium ${
                      isActive ? 'bg-primary text-primary-foreground' : 'text-ink hover:bg-surface-subtle'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              ))}
              <NavLink
                to={isAuthenticated ? '/account/orders' : `/shop/${shop.slug}/track`}
                onClick={() => setIsMobileMenuOpen(false)}
                className="block px-3 py-2.5 rounded-lg text-sm font-medium text-ink hover:bg-surface-subtle"
              >
                {isAuthenticated ? 'Đơn của tôi' : 'Tra cứu đơn'}
              </NavLink>
              {isAuthenticated ? (
                <button
                  type="button"
                  onClick={() => {
                    setIsMobileMenuOpen(false);
                    void logout();
                  }}
                  className="w-full text-left px-3 py-2.5 rounded-lg text-sm font-medium text-red-600 hover:bg-red-50 cursor-pointer"
                >
                  Đăng xuất ({user?.displayName || 'Tài khoản'})
                </button>
              ) : (
                <NavLink
                  to="/login"
                  onClick={() => setIsMobileMenuOpen(false)}
                  className="block px-3 py-2.5 rounded-lg text-sm font-medium text-primary hover:bg-primary-soft"
                >
                  Đăng nhập / Tạo tài khoản
                </NavLink>
              )}
            </nav>

            <div className="pt-4 border-t border-border-default text-xs text-ink-muted space-y-1.5">
              <a href={`tel:${shop.phone}`} className="flex items-center gap-2 text-primary font-medium">
                <Phone className="w-3.5 h-3.5" />
                {shop.phone}
              </a>
            </div>
          </div>
        </Drawer>
      </div>
    </TenantThemeScope>
  );
};
