import React, { useEffect, useRef, useState } from 'react';
import { Link, useOutletContext } from 'react-router-dom';
import gsap from 'gsap';
import { useGSAP } from '@gsap/react';
import { ArrowRight, Calendar, CheckCircle2, ShieldCheck, Sparkles } from 'lucide-react';
import { catalogApi, type CategoryDto, type ProductDto } from '@/domains/catalog';
import type { Shop } from '@/domains/tenant';
import { Button, LoadingState } from '@/shared/ui';
import { StorefrontProductCard } from '../catalog/StorefrontProductCard';

gsap.registerPlugin(useGSAP);

export const StorefrontHomePage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const heroRef = useRef<HTMLDivElement>(null);
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [categories, setCategories] = useState<CategoryDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    let active = true;
    setIsLoading(true);
    Promise.all([
      catalogApi.getStorefrontProducts(shop.slug),
      catalogApi.getStorefrontCategories(shop.slug).catch(() => [] as CategoryDto[]),
    ])
      .then(([list, cats]) => {
        if (active) {
          setProducts(list);
          setCategories(cats);
        }
      })
      .catch(() => {
        if (active) {
          setProducts([]);
          setCategories([]);
        }
      })
      .finally(() => {
        if (active) setIsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [shop.slug]);

  useGSAP(
    () => {
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      gsap.from('.hero-enter', {
        y: 16,
        opacity: 0,
        duration: 0.45,
        stagger: 0.08,
        ease: 'power2.out',
        clearProps: 'transform,opacity',
      });
    },
    { scope: heroRef }
  );

  return (
    <div ref={heroRef} className="space-y-12">
      {/* Editorial Hero */}
      <section className="relative border-b border-border-default bg-surface-subtle/70 overflow-hidden">
        <div
          className="absolute inset-0 opacity-12 pointer-events-none"
          style={{
            background: `radial-gradient(circle at 85% 20%, ${shop.accentColor || '#713F4B'}, transparent 60%)`,
          }}
        />
        <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-12 sm:py-16 relative z-10">
          <div className={shop.heroImageUrl ? 'grid grid-cols-1 lg:grid-cols-12 gap-8 items-center' : ''}>
            <div className={shop.heroImageUrl ? 'lg:col-span-7 space-y-5' : 'max-w-2xl space-y-5'}>
              <span className="hero-enter inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-surface border border-border-default text-[11px] font-semibold text-ink-muted">
                <Sparkles className="w-3.5 h-3.5 text-primary" />
                {shop.heroBadge || `${shop.name} · Bộ sưu tập thiết kế`}
              </span>
              <h1 className="hero-enter font-display text-3xl sm:text-5xl font-bold text-ink tracking-tight leading-tight">
                {shop.heroTitle || 'Trang phục thiết kế cho những dịp đáng nhớ.'}
              </h1>
              <p className="hero-enter text-sm sm:text-base text-ink-muted leading-relaxed">
                {shop.heroSubtitle ||
                  `${shop.description} Kiểm tra tồn trống theo đúng ngày sự kiện, đặt giữ chỗ minh bạch và thử đồ trực tiếp tại cửa hàng.`}
              </p>
              <div className="hero-enter flex flex-wrap items-center gap-3 pt-1">
                <Link to={`/shop/${shop.slug}/products`}>
                  <Button variant="primary" size="lg" rightIcon={<ArrowRight className="w-4 h-4" />}>
                    Xem Bộ Sưu Tập
                  </Button>
                </Link>
                <Link to={`/shop/${shop.slug}/fitting`}>
                  <Button variant="outline" size="lg" leftIcon={<Calendar className="w-4 h-4" />}>
                    Đặt Lịch Thử Đồ
                  </Button>
                </Link>
              </div>
            </div>

            {shop.heroImageUrl && (
              <div className="hero-enter lg:col-span-5">
                <div className="rounded-2xl overflow-hidden border border-border-default bg-surface shadow-card aspect-[4/3] sm:aspect-[16/10] lg:aspect-[4/3]">
                  <img
                    src={shop.heroImageUrl}
                    alt={shop.heroTitle || shop.name}
                    className="w-full h-full object-cover"
                  />
                </div>
              </div>
            )}
          </div>
        </div>
      </section>

      {/* Featured Products */}
      <section className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 space-y-6">
        <div className="flex items-end justify-between gap-4">
          <div>
            <h2 className="font-display text-2xl font-bold text-ink">Thiết kế nổi bật</h2>
            <p className="text-xs text-ink-muted mt-1">
              Chọn mẫu để kiểm tra số lượng còn trống theo ngày nhận & trả thực tế.
            </p>
          </div>
          <Link
            to={`/shop/${shop.slug}/products`}
            className="text-xs font-semibold text-primary hover:underline inline-flex items-center gap-1 shrink-0"
          >
            Xem tất cả ({products.length})
            <ArrowRight className="w-3.5 h-3.5" />
          </Link>
        </div>

        {categories.length > 0 && (
          <div className="flex items-center gap-2 overflow-x-auto pb-1">
            <Link
              to={`/shop/${shop.slug}/products`}
              className="px-3.5 py-1.5 rounded-full text-xs font-semibold bg-primary text-white shrink-0 transition-opacity hover:opacity-90"
            >
              Tất cả ({products.length})
            </Link>
            {categories.map((cat) => (
              <Link
                key={cat.id}
                to={`/shop/${shop.slug}/products?category=${encodeURIComponent(cat.id)}`}
                className="px-3.5 py-1.5 rounded-full text-xs font-medium bg-surface border border-border-default text-ink-muted hover:text-ink hover:border-primary/40 shrink-0 transition-colors"
              >
                {cat.name}
              </Link>
            ))}
          </div>
        )}

        {isLoading ? (
          <LoadingState message="Đang tải bộ sưu tập cửa hàng..." />
        ) : products.length === 0 ? (
          <div className="p-10 rounded-2xl border border-dashed border-border-default text-center text-xs text-ink-muted">
            Cửa hàng đang cập nhật sản phẩm mới. Vui lòng quay lại sau hoặc đặt lịch thử đồ trực tiếp.
          </div>
        ) : (
          <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4 sm:gap-5">
            {products.slice(0, 8).map((p) => (
              <StorefrontProductCard key={p.id} shopSlug={shop.slug} product={p} />
            ))}
          </div>
        )}
      </section>

      {/* 3-Step Transparent Rental Process */}
      <section className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8">
        <div className="rounded-2xl border border-border-default bg-surface p-6 sm:p-8 space-y-6">
          <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-primary">
            <ShieldCheck className="w-4 h-4" />
            Quy trình thuê 3 bước minh bạch
          </div>
          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            <div className="space-y-1.5">
              <span className="font-mono text-xs font-bold text-primary">01 · GIỮ CHỖ 30%</span>
              <h3 className="text-sm font-semibold text-ink">Chọn mẫu & ngày sử dụng</h3>
              <p className="text-xs text-ink-muted leading-relaxed">
                Hệ thống kiểm tra số lượng trống theo từng size và giữ chỗ trong 15 phút để bạn chuyển khoản cọc 30%.
              </p>
            </div>
            <div className="space-y-1.5">
              <span className="font-mono text-xs font-bold text-primary">02 · NHẬN ĐỒ & CỌC THẾ CHÂN</span>
              <h3 className="text-sm font-semibold text-ink">Kiểm đủ phụ kiện khi nhận</h3>
              <p className="text-xs text-ink-muted leading-relaxed">
                Thanh toán phần thuê còn lại (70%) và tiền cọc thế chân khi nhận trang phục đã hấp sấy sạch sẽ.
              </p>
            </div>
            <div className="space-y-1.5">
              <span className="font-mono text-xs font-bold text-primary">03 · TRẢ ĐỒ & HOÀN CỌC NGAY</span>
              <h3 className="text-sm font-semibold text-ink flex items-center gap-1.5">
                Tất toán 1 bước minh bạch
                <CheckCircle2 className="w-3.5 h-3.5 text-status-success" />
              </h3>
              <p className="text-xs text-ink-muted leading-relaxed">
                Kiểm tra phụ kiện đi kèm (miễn phí trễ nhẹ trong {shop.lateReturnGraceMinutes ?? 60} phút ân hạn) và hoàn cọc ngay khi trả đồ.
              </p>
            </div>
          </div>
        </div>
      </section>
    </div>
  );
};
