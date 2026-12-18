import { useEffect, useMemo, useRef, useState, type FC } from 'react';
import { Link } from 'react-router-dom';
import gsap from 'gsap';
import { useGSAP } from '@gsap/react';
import {
  ArrowRight,
  CalendarClock,
  CheckCircle2,
  Layers,
  ShieldCheck,
  Sparkles,
  Store,
} from 'lucide-react';
import { reportingApi, type PlatformPlanDto } from '@/domains/reporting';
import type { Shop } from '@/domains/tenant';
import { Button } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

gsap.registerPlugin(useGSAP);

interface MarketingHomePageProps {
  onGoToStorefront: () => void;
  onGoToDashboard: () => void;
  onOpenCreateShop: () => void;
  currentShop?: Shop | null;
}

const PILLARS = [
  {
    number: '01',
    icon: Layers,
    title: 'Quản lý cho thuê theo size & ngày',
    description:
      'Kiểm soát tồn khả dụng tự động theo từng khoảng ngày nhận – trả cộng 24h đệm giặt ủi, chống đặt trùng lịch ngay trong DB.',
  },
  {
    number: '02',
    icon: CalendarClock,
    title: 'Đặt lịch thử đồ chọn khung giờ trống',
    description:
      'Khách chọn thẳng giờ còn chỗ trên Storefront dựa trên sức chứa phòng thử của cửa hàng — không cần tạo tài khoản.',
  },
  {
    number: '03',
    icon: ShieldCheck,
    title: 'Thu chi, bán hàng & cọc 1 bước',
    description:
      'Đối soát cọc giữ chỗ 30%, giao nhận checklist phụ kiện, tính hoàn cọc 1 bước khi trả đồ và bán hàng sở hữu POS/Online.',
  },
];

const LOOKBOOK = [
  {
    name: 'Emerald Evening',
    category: 'Đầm dạ hội',
    image: '/images/demo/product-emerald-gown.jpg',
  },
  {
    name: 'Lụa Việt Hoàng Triều',
    category: 'Áo dài thiết kế',
    image: '/images/demo/product-silk-aodai.jpg',
  },
  {
    name: 'Velvet Nocturne',
    category: 'Đầm nhung tiệc tối',
    image: '/images/demo/product-velvet-dress.jpg',
  },
];

const FALLBACK_PLANS: PlatformPlanDto[] = [
  {
    id: 'trial',
    code: 'TRIAL',
    name: 'Dùng thử (Trial)',
    staffLimit: 5,
    productLimit: 50,
    pricePerMonth: 0,
    isActive: true,
  },
  {
    id: 'pro',
    code: 'PRO',
    name: 'Chuyên nghiệp (Pro)',
    staffLimit: 20,
    productLimit: 500,
    pricePerMonth: 499000,
    isActive: true,
  },
];

function getPlanGridClass(count: number): string {
  if (count <= 1) return 'grid grid-cols-1 max-w-md mx-auto gap-6';
  if (count === 2) return 'grid grid-cols-1 md:grid-cols-2 max-w-4xl mx-auto gap-6';
  if (count === 4) return 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-6';
  return 'grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-6';
}

export const MarketingHomePage: FC<MarketingHomePageProps> = ({
  onGoToStorefront,
  onGoToDashboard,
  onOpenCreateShop,
  currentShop,
}) => {
  const rootRef = useRef<HTMLDivElement>(null);
  const [publicPlans, setPublicPlans] = useState<PlatformPlanDto[]>(FALLBACK_PLANS);

  useEffect(() => {
    let active = true;
    reportingApi
      .listPublicPlans()
      .then((data) => {
        if (active && Array.isArray(data) && data.length > 0) {
          setPublicPlans(data);
        }
      })
      .catch(() => {
        // Keep fallback plans if public endpoint is unavailable
      });
    return () => {
      active = false;
    };
  }, []);

  const displayPlans = useMemo(() => {
    return publicPlans.map((plan, idx) => {
      const isTrial = plan.code.toUpperCase() === 'TRIAL';
      const isPaid = (plan.pricePerMonth ?? 0) > 0;
      const featured =
        publicPlans.length === 1
          ? true
          : plan.code.toUpperCase() === 'PRO' || (!publicPlans.some((p) => p.code.toUpperCase() === 'PRO') && idx === 1);
      return {
        id: plan.id,
        code: plan.code,
        name: plan.name,
        price: isPaid && plan.pricePerMonth != null ? formatVnd(plan.pricePerMonth) : '0đ',
        cadence: isTrial ? '30 ngày' : 'tháng',
        description: isTrial
          ? 'Trải nghiệm trọn vẹn cho cửa hàng mới lên số hóa.'
          : 'Phù hợp cửa hàng vận hành ổn định, mở rộng doanh thu thuê & bán.',
        features: [
          `${plan.productLimit} sản phẩm · ${plan.staffLimit} nhân sự`,
          'Storefront & đặt lịch thử đồ',
          isPaid ? 'Báo cáo doanh thu, sổ quỹ & tiền cọc' : 'Đặt thuê & hoàn cọc 1 bước',
        ],
        featured,
      };
    });
  }, [publicPlans]);

  useGSAP(
    () => {
      if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
      gsap.from('[data-enter]', {
        y: 16,
        opacity: 0,
        duration: 0.55,
        stagger: 0.08,
        ease: 'power2.out',
        clearProps: 'transform,opacity',
      });
    },
    { scope: rootRef }
  );

  return (
    <div ref={rootRef} className="bg-canvas text-ink font-sans">
      {/* 1. Editorial Hero */}
      <section className="border-b border-border-default bg-surface">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-12 sm:py-16 lg:py-20 grid grid-cols-1 lg:grid-cols-12 gap-10 lg:gap-14 items-center">
          <div className="lg:col-span-7 space-y-6">
            <div
              data-enter
              className="inline-flex items-center gap-2 px-3 py-1 rounded-full bg-primary-soft text-primary text-xs font-semibold"
            >
              <Sparkles className="w-3.5 h-3.5" />
              <span>Nền tảng SaaS Cho Thuê & Bán Thời Trang Tinh Gọn</span>
            </div>

            <h1
              data-enter
              className="font-display text-4xl sm:text-5xl lg:text-[4rem] font-medium leading-[1.08] tracking-[-0.025em] text-ink"
            >
              Vận hành tiệm áo dài & đầm tiệc{' '}
              <span className="italic text-primary">nhẹ nhàng, không lệch lịch.</span>
            </h1>

            <p data-enter className="text-sm sm:text-base text-ink-muted leading-relaxed max-w-xl">
              Quản lý cho thuê theo size và ngày · Đặt lịch thử đồ chọn khung giờ trống · Thu chi & hoàn cọc 1 bước trên một hệ thống thống nhất.
            </p>

            <div data-enter className="flex flex-wrap items-center gap-3 pt-1">
              <Button
                variant="primary"
                size="lg"
                rightIcon={<ArrowRight className="w-4 h-4" />}
                onClick={onOpenCreateShop}
              >
                Dùng thử 30 ngày
              </Button>
              <Button
                variant="outline"
                size="lg"
                leftIcon={<Store className="w-4 h-4" />}
                onClick={onGoToStorefront}
              >
                {currentShop ? `Xem Storefront (${currentShop.name})` : 'Mở cửa hàng ngay'}
              </Button>
              <Button variant="ghost" size="lg" onClick={onGoToDashboard}>
                Vào Bàn làm việc
              </Button>
            </div>
          </div>

          <div data-enter className="lg:col-span-5">
            <div className="overflow-hidden rounded-2xl border border-border-default bg-surface-subtle shadow-card aspect-[4/5]">
              <img
                src="/images/demo/hero-fashion-rental.jpg"
                alt="Không gian trưng bày trang phục dạ hội và áo dài tại atelier"
                width={800}
                height={1000}
                fetchPriority="high"
                className="w-full h-full object-cover"
              />
            </div>
          </div>
        </div>
      </section>

      {/* 2. Three Operational Pillars */}
      <section className="border-b border-border-default bg-canvas">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 sm:py-18 space-y-10">
          <div className="max-w-2xl space-y-2">
            <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary block">
              Quy trình thực chiến cho chủ tiệm
            </span>
            <h2 className="font-display text-2xl sm:text-3xl font-semibold text-ink">
              Tối giản thao tác quầy, chuẩn xác tồn kho và dòng tiền
            </h2>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
            {PILLARS.map((item) => {
              const Icon = item.icon;
              return (
                <article
                  key={item.number}
                  className="p-6 rounded-2xl border border-border-default bg-surface space-y-3 shadow-card"
                >
                  <div className="flex items-center justify-between">
                    <span className="font-mono text-xs font-semibold text-primary">
                      {item.number}
                    </span>
                    <div className="w-9 h-9 rounded-lg bg-primary-soft text-primary flex items-center justify-center">
                      <Icon className="w-4 h-4" />
                    </div>
                  </div>
                  <h3 className="text-base font-semibold text-ink">{item.title}</h3>
                  <p className="text-xs sm:text-sm text-ink-muted leading-relaxed">
                    {item.description}
                  </p>
                </article>
              );
            })}
          </div>
        </div>
      </section>

      {/* 3. Boutique Lookbook Preview */}
      <section className="border-b border-border-default bg-surface">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 sm:py-18 space-y-8">
          <div className="flex flex-wrap items-end justify-between gap-4">
            <div className="space-y-1.5">
              <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary block">
                Trải nghiệm Storefront mẫu
              </span>
              <h2 className="font-display text-2xl sm:text-3xl font-semibold text-ink">
                Tôn vinh từng thiết kế trên cửa hàng riêng
              </h2>
            </div>
            <Link to={currentShop ? `/shop/${currentShop.slug}/products` : '/register'}>
              <Button variant="outline" size="sm" rightIcon={<ArrowRight className="w-3.5 h-3.5" />}>
                {currentShop ? 'Khám phá bộ sưu tập' : 'Mở cửa hàng của bạn'}
              </Button>
            </Link>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-6">
            {LOOKBOOK.map((piece) => (
              <Link
                key={piece.name}
                to={currentShop ? `/shop/${currentShop.slug}/products` : '/register'}
                className="group block rounded-2xl border border-border-default bg-surface-subtle overflow-hidden transition-transform duration-200 hover:-translate-y-0.5"
              >
                <div className="aspect-[3/4] overflow-hidden">
                  <img
                    src={piece.image}
                    alt={`${piece.name} - ${piece.category}`}
                    width={600}
                    height={800}
                    loading="lazy"
                    className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-[1.02]"
                  />
                </div>
                <div className="p-4 flex items-center justify-between gap-2">
                  <span className="text-sm font-semibold text-ink">{piece.name}</span>
                  <span className="text-xs text-ink-muted">{piece.category}</span>
                </div>
              </Link>
            ))}
          </div>
        </div>
      </section>

      {/* 4. Compact SaaS Pricing */}
      <section className="bg-canvas">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8 py-14 sm:py-18 space-y-10">
          <div className="max-w-xl space-y-1.5">
            <span className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary block">
              Bảng gói dịch vụ SaaS
            </span>
            <h2 className="font-display text-2xl sm:text-3xl font-semibold text-ink">
              Bắt đầu miễn phí 30 ngày, nâng cấp theo quy mô tiệm
            </h2>
          </div>

          <div className={getPlanGridClass(displayPlans.length)}>
            {displayPlans.map((plan) => (
              <article
                key={plan.id}
                className={`p-6 rounded-2xl border bg-surface flex flex-col justify-between space-y-5 shadow-card ${
                  plan.featured ? 'border-primary ring-1 ring-primary/20' : 'border-border-default'
                }`}
              >
                <div className="space-y-3">
                  <div className="flex items-center justify-between">
                    <h3 className="text-base font-bold text-ink">{plan.name}</h3>
                    {plan.featured && (
                      <span className="px-2.5 py-0.5 rounded-full bg-primary-soft text-primary text-[11px] font-semibold">
                        Khuyên dùng
                      </span>
                    )}
                  </div>
                  <div className="flex items-baseline gap-1 font-mono tabular-nums">
                    <strong className="text-3xl font-bold text-ink">{plan.price}</strong>
                    <span className="text-xs text-ink-muted">/ {plan.cadence}</span>
                  </div>
                  <p className="text-xs text-ink-muted">{plan.description}</p>
                  <ul className="space-y-2 pt-2 text-xs text-ink">
                    {plan.features.map((feat) => (
                      <li key={feat} className="flex items-center gap-2">
                        <CheckCircle2 className="w-3.5 h-3.5 text-status-success shrink-0" />
                        <span>{feat}</span>
                      </li>
                    ))}
                  </ul>
                </div>

                <Button
                  variant={plan.featured ? 'primary' : 'outline'}
                  size="md"
                  className="w-full"
                  onClick={onOpenCreateShop}
                >
                  Đăng ký gói {plan.name}
                </Button>
              </article>
            ))}
          </div>
        </div>
      </section>
    </div>
  );
};
