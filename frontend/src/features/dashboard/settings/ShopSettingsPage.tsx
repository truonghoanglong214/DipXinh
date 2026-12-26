import React, { useEffect, useRef, useState } from 'react';
import { NavLink, useOutletContext } from 'react-router-dom';
import { Eye, ImagePlus, Save, Store, Trash2 } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { catalogApi } from '@/domains/catalog';
import { fittingApi } from '@/domains/rental';
import { shopApi, type Shop, type SubscriptionQuotaSummary } from '@/domains/tenant';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  ErrorState,
  FormField,
  Input,
  LoadingState,
  MoneyInput,
  Select,
  Switch,
  Tabs,
  TenantThemeScope,
  Textarea,
  useToast,
} from '@/shared/ui';

function safeJsonParse(raw: string | undefined): Record<string, string> {
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return typeof parsed === 'object' && parsed !== null ? parsed : {};
  } catch {
    return {};
  }
}

export const ShopSettingsPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { refreshShops } = useAuth();
  const { toast } = useToast();
  const logoInputRef = useRef<HTMLInputElement | null>(null);
  const heroImageInputRef = useRef<HTMLInputElement | null>(null);

  const [activeTab, setActiveTab] = useState<'brand' | 'ops' | 'delivery'>('brand');
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [isUploadingLogo, setIsUploadingLogo] = useState(false);
  const [isUploadingHero, setIsUploadingHero] = useState(false);
  const [quota, setQuota] = useState<SubscriptionQuotaSummary | null>(null);

  const [storeEnabled, setStoreEnabled] = useState(true);
  const [accentColor, setAccentColor] = useState('#713F4B');
  const [logoUrl, setLogoUrl] = useState('');
  const [tagline, setTagline] = useState('');
  const [announcement, setAnnouncement] = useState('');
  const [heroBadge, setHeroBadge] = useState('');
  const [heroTitle, setHeroTitle] = useState('');
  const [heroSubtitle, setHeroSubtitle] = useState('');
  const [heroImageUrl, setHeroImageUrl] = useState('');
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [description, setDescription] = useState('');
  const [openTime, setOpenTime] = useState('09:00');
  const [closeTime, setCloseTime] = useState('21:00');
  const [bankName, setBankName] = useState('');
  const [bankAccountNumber, setBankAccountNumber] = useState('');
  const [bankAccountName, setBankAccountName] = useState('');

  const [bufferHours, setBufferHours] = useState(24);
  const [graceMinutes, setGraceMinutes] = useState(60);
  const [verificationHoldHours, setVerificationHoldHours] = useState(12);
  const [codConfirmationHours, setCodConfirmationHours] = useState(24);
  const [pickupNoShowHours, setPickupNoShowHours] = useState(6);
  const [saleReturnWindowDays, setSaleReturnWindowDays] = useState(7);
  const [fittingSlotMinutes, setFittingSlotMinutes] = useState(30);
  const [fittingCapacity, setFittingCapacity] = useState(2);
  const [fittingBufferMinutes, setFittingBufferMinutes] = useState(0);
  const [shippingFee, setShippingFee] = useState(0);
  const [freeShippingThreshold, setFreeShippingThreshold] = useState(0);
  const [aiStylistEnabled, setAiStylistEnabled] = useState(true);
  const [aiStylistPersona, setAiStylistPersona] = useState('');
  const [aiMonthlyTurnLimit, setAiMonthlyTurnLimit] = useState(500);

  const loadSettings = React.useCallback(() => {
    let active = true;
    setIsLoading(true);
    setLoadError(null);
    Promise.all([
      shopApi.getSettings(shop.id),
      shopApi.getSubscriptionQuota(shop.id),
      fittingApi.getFittingPolicy(shop.id),
    ])
      .then(([settings, sub, fitting]) => {
        if (!active) return;
        setStoreEnabled(settings.storeEnabled ?? true);
        const theme = safeJsonParse(settings.storefrontTheme);
        setAccentColor(theme.primaryColor || theme.accentColor || shop.accentColor || '#713F4B');
        setLogoUrl(theme.logoUrl || shop.logoUrl || '');
        setTagline(theme.tagline || shop.tagline || '');
        setAnnouncement(theme.announcement || shop.announcement || '');
        setHeroBadge(theme.heroBadge || shop.heroBadge || '');
        setHeroTitle(theme.heroTitle || shop.heroTitle || '');
        setHeroSubtitle(theme.heroSubtitle || shop.heroSubtitle || '');
        setHeroImageUrl(theme.heroImageUrl || shop.heroImageUrl || '');
        setPhone(theme.phone || shop.phone || '');
        setAddress(theme.address || shop.address || '');
        setDescription(theme.description || shop.description || '');

        const hours = safeJsonParse(settings.businessHours);
        setOpenTime(hours.open || '09:00');
        setCloseTime(hours.close || '21:00');

        const bank = safeJsonParse(settings.bankAccountInfo);
        setBankName(bank.bankName || '');
        setBankAccountNumber(bank.accountNumber || '');
        setBankAccountName(bank.accountName || '');

        setBufferHours(settings.postReturnBufferHours ?? 24);
        setGraceMinutes(settings.lateReturnGraceMinutes ?? 60);
        setVerificationHoldHours(settings.verificationHoldHours ?? 12);
        setCodConfirmationHours(settings.codConfirmationHours ?? 24);
        setPickupNoShowHours(settings.pickupNoShowHours ?? 6);
        setSaleReturnWindowDays(settings.saleReturnWindowDays ?? 7);
        setFittingSlotMinutes(fitting.slotMinutes ?? 30);
        setFittingCapacity(fitting.capacity ?? 2);
        setFittingBufferMinutes(fitting.bufferMinutes ?? 0);
        setShippingFee(settings.shippingFee ?? 0);
        setFreeShippingThreshold(settings.freeShippingThreshold ?? 0);
        setAiStylistEnabled(settings.aiStylistEnabled ?? true);
        setAiStylistPersona(settings.aiStylistPersona ?? '');
        setAiMonthlyTurnLimit(settings.aiMonthlyTurnLimit ?? 500);
        setQuota(sub);
      })
      .catch((err) => {
        if (active) {
          setLoadError(err instanceof Error ? err.message : 'Không thể tải cấu hình cửa hàng.');
        }
      })
      .finally(() => {
        if (active) setIsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [shop.accentColor, shop.id]);

  useEffect(() => {
    return loadSettings();
  }, [loadSettings]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setIsSaving(true);
    try {
      await Promise.all([
        shopApi.updateSettings(shop.id, {
          storeEnabled,
          storefrontTheme: JSON.stringify({
            primaryColor: accentColor,
            accentColor,
            fontFamily: 'Be Vietnam Pro',
            ...(logoUrl.trim() ? { logoUrl: logoUrl.trim() } : {}),
            ...(tagline.trim() ? { tagline: tagline.trim() } : {}),
            ...(announcement.trim() ? { announcement: announcement.trim() } : {}),
            ...(heroBadge.trim() ? { heroBadge: heroBadge.trim() } : {}),
            ...(heroTitle.trim() ? { heroTitle: heroTitle.trim() } : {}),
            ...(heroSubtitle.trim() ? { heroSubtitle: heroSubtitle.trim() } : {}),
            ...(heroImageUrl.trim() ? { heroImageUrl: heroImageUrl.trim() } : {}),
            ...(phone.trim() ? { phone: phone.trim() } : {}),
            ...(address.trim() ? { address: address.trim() } : {}),
            ...(description.trim() ? { description: description.trim() } : {}),
          }),
          businessHours: JSON.stringify({ open: openTime, close: closeTime }),
          bankAccountInfo: JSON.stringify({
            bankName: bankName.trim(),
            accountNumber: bankAccountNumber.trim(),
            accountName: bankAccountName.trim(),
          }),
          postReturnBufferHours: bufferHours,
          lateReturnGraceMinutes: graceMinutes,
          verificationHoldHours,
          codConfirmationHours,
          pickupNoShowHours,
          saleReturnWindowDays,
          shippingFee,
          freeShippingThreshold: freeShippingThreshold > 0 ? freeShippingThreshold : null,
          aiStylistEnabled,
          aiStylistPersona: aiStylistPersona.trim(),
        }),
        fittingApi.updateFittingPolicy(shop.id, {
          slotMinutes: fittingSlotMinutes,
          capacity: fittingCapacity,
          bufferMinutes: fittingBufferMinutes,
        }),
      ]);
      await refreshShops().catch(() => {});
      toast.success('Đã lưu cấu hình cửa hàng');
    } catch (err) {
      toast.error('Không thể lưu cấu hình', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSaving(false);
    }
  };

  if (isLoading) {
    return <LoadingState message="Đang tải cấu hình cửa hàng..." />;
  }

  if (loadError) {
    return (
      <ErrorState
        title="Không thể tải cấu hình cửa hàng"
        message={loadError}
        onRetry={() => {
          loadSettings();
        }}
      />
    );
  }

  return (
    <form onSubmit={handleSave} className="space-y-6">
      <PageHeader
        title="Cấu hình Cửa hàng & Vận hành"
        subtitle="Thiết lập giờ mở cửa, tài khoản nhận cọc chuyển khoản, đệm giặt ủi (24h) và phí giao hàng."
        actions={
          <div className="flex items-center gap-2">
            <NavLink to={`/shop/${shop.slug}`}>
              <Button type="button" variant="outline" size="sm" leftIcon={<Store className="w-4 h-4" />}>
                Xem Storefront
              </Button>
            </NavLink>
            <Button
              type="submit"
              variant="primary"
              size="sm"
              leftIcon={<Save className="w-4 h-4" />}
              isLoading={isSaving}
            >
              Lưu cấu hình
            </Button>
          </div>
        }
      />

      <Tabs
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as 'brand' | 'ops' | 'delivery')}
        items={[
          { id: 'brand', label: 'Nhận diện & Ngân hàng' },
          { id: 'ops', label: 'Vận hành Cho thuê' },
          { id: 'delivery', label: 'Giao hàng & Gói cước' },
        ]}
      />

      {activeTab === 'brand' && (
        <Card>
          <CardContent className="p-5 sm:p-6 space-y-5">
            <div className="flex items-center justify-between gap-4">
              <div>
                <h2 className="text-sm font-semibold text-ink">Trạng thái Storefront</h2>
                <p className="text-xs text-ink-muted">Cho phép khách truy cập và đặt thuê trên trang công khai.</p>
              </div>
              <Switch
                checked={storeEnabled}
                onChange={setStoreEnabled}
                label={storeEnabled ? 'Đang mở' : 'Tạm đóng'}
              />
            </div>

            <div className="pt-4 border-t border-border-subtle flex flex-wrap items-center justify-between gap-4">
              <div className="flex items-center gap-3.5">
                {logoUrl ? (
                  <img
                    src={logoUrl}
                    alt={shop.name}
                    className="w-14 h-14 rounded-xl object-cover border border-border-default shadow-card shrink-0"
                  />
                ) : (
                  <div
                    className="w-14 h-14 rounded-xl flex items-center justify-center text-white font-bold text-lg shadow-card shrink-0"
                    style={{ backgroundColor: accentColor || '#713F4B' }}
                  >
                    {shop.name.charAt(0)}
                  </div>
                )}
                <div>
                  <h3 className="text-sm font-semibold text-ink">Logo cửa hàng</h3>
                  <p className="text-xs text-ink-muted">
                    Hiển thị trên đầu trang Storefront và thanh quản trị. Hỗ trợ PNG, JPG, WEBP.
                  </p>
                </div>
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <input
                  ref={logoInputRef}
                  type="file"
                  accept="image/png,image/jpeg,image/webp"
                  className="hidden"
                  onChange={async (e) => {
                    const file = e.target.files?.[0];
                    e.target.value = '';
                    if (!file) return;
                    setIsUploadingLogo(true);
                    try {
                      const uploadedUrl = await catalogApi.uploadMedia(shop.id, file);
                      setLogoUrl(uploadedUrl);
                      toast.success('Đã tải logo lên', {
                        description: 'Bấm "Lưu cấu hình" để áp dụng ra Storefront.',
                      });
                    } catch (err) {
                      toast.error('Không thể tải logo lên', {
                        description: err instanceof Error ? err.message : undefined,
                      });
                    } finally {
                      setIsUploadingLogo(false);
                    }
                  }}
                />
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  leftIcon={<ImagePlus className="w-3.5 h-3.5" />}
                  isLoading={isUploadingLogo}
                  onClick={() => logoInputRef.current?.click()}
                >
                  {logoUrl ? 'Đổi logo' : 'Tải logo lên'}
                </Button>
                {logoUrl && (
                  <Button
                    type="button"
                    variant="ghost"
                    size="sm"
                    leftIcon={<Trash2 className="w-3.5 h-3.5" />}
                    onClick={() => setLogoUrl('')}
                  >
                    Xóa logo
                  </Button>
                )}
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <FormField label="Màu nhấn thương hiệu">
                <div className="flex items-center gap-2">
                  <input
                    type="color"
                    value={accentColor}
                    onChange={(e) => setAccentColor(e.target.value)}
                    className="w-10 h-10 rounded-lg border border-border-default cursor-pointer"
                    aria-label="Chọn màu nhấn"
                  />
                  <Input
                    value={accentColor}
                    onChange={(e) => setAccentColor(e.target.value)}
                    className="font-mono"
                  />
                </div>
              </FormField>
              <FormField label="Giờ mở cửa">
                <Input type="time" value={openTime} onChange={(e) => setOpenTime(e.target.value)} />
              </FormField>
              <FormField label="Giờ đóng cửa">
                <Input type="time" value={closeTime} onChange={(e) => setCloseTime(e.target.value)} />
              </FormField>
            </div>

            {/* Live Storefront Brand Preview */}
            <div className="rounded-xl border border-border-default bg-surface-subtle/60 p-4 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Eye className="w-4 h-4 text-ink-muted" />
                  <span className="text-xs font-semibold text-ink">
                    Xem trước Storefront trực tiếp
                  </span>
                </div>
                <span className="text-[11px] text-ink-muted">
                  Tự động cập nhật khi bạn đổi logo hoặc màu nhấn · Bấm &ldquo;Lưu cấu hình&rdquo; để áp dụng
                </span>
              </div>

              <TenantThemeScope accentColor={accentColor || '#713F4B'}>
                <div className="rounded-xl border border-border-default bg-canvas overflow-hidden shadow-card">
                  {announcement.trim() && (
                    <div className="px-4 py-1.5 bg-primary text-white text-[11px] font-medium text-center truncate">
                      {announcement.trim()}
                    </div>
                  )}
                  {/* Mini Storefront Header Preview */}
                  <div className="px-4 py-2.5 bg-surface border-b border-border-default flex items-center justify-between gap-3">
                    <div className="flex items-center gap-2.5 min-w-0">
                      {logoUrl ? (
                        <img
                          src={logoUrl}
                          alt={shop.name}
                          className="w-8 h-8 rounded-lg object-cover border border-border-default shrink-0"
                        />
                      ) : (
                        <div className="w-8 h-8 rounded-lg bg-primary text-white font-bold text-xs flex items-center justify-center shrink-0">
                          {shop.name.charAt(0)}
                        </div>
                      )}
                      <div className="min-w-0">
                        <div className="font-display text-sm font-bold text-ink truncate leading-tight">
                          {shop.name}
                        </div>
                        <div className="text-[9px] uppercase tracking-[0.12em] text-ink-muted truncate">
                          {tagline.trim() || 'Atelier Rental & Boutique'}
                        </div>
                      </div>
                    </div>
                    <div className="hidden sm:flex items-center gap-1.5 text-[11px]">
                      <span className="px-2.5 py-1 rounded-md bg-primary-soft text-primary font-semibold">
                        Khám phá
                      </span>
                      <span className="px-2.5 py-1 rounded-md text-ink-muted">Bộ sưu tập</span>
                      <span className="px-2.5 py-1 rounded-md text-ink-muted">Hẹn thử đồ</span>
                    </div>
                    <div className="px-3 py-1.5 rounded-lg bg-primary text-white text-[11px] font-semibold shrink-0">
                      Đặt lịch thử đồ
                    </div>
                  </div>

                  {/* Mini Hero / Product Accent Preview */}
                  <div className="px-4 py-3.5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                    <div className="space-y-1.5 min-w-0 flex-1">
                      <span className="inline-flex items-center px-2 py-0.5 rounded-full bg-primary-soft text-primary text-[10px] font-semibold">
                        {heroBadge.trim() || `${shop.name} · Bộ sưu tập thiết kế`}
                      </span>
                      <div className="font-display text-sm font-bold text-ink truncate">
                        {heroTitle.trim() || 'Trang phục thiết kế cho những dịp đáng nhớ.'}
                      </div>
                      <p className="text-xs text-ink-muted line-clamp-2">
                        {heroSubtitle.trim() ||
                          description.trim() ||
                          'Kiểm tra tồn trống theo đúng ngày sự kiện, đặt giữ chỗ minh bạch và thử đồ trực tiếp tại cửa hàng.'}
                      </p>
                      <div className="text-[11px] text-ink-muted">
                        Mở cửa {openTime} – {closeTime} · Màu nhấn{' '}
                        <span className="font-mono font-semibold text-primary">{accentColor}</span>
                      </div>
                    </div>
                    {heroImageUrl ? (
                      <img
                        src={heroImageUrl}
                        alt="Ảnh bìa Hero"
                        className="w-28 h-20 rounded-lg object-cover border border-border-default shrink-0"
                      />
                    ) : (
                      <span className="text-[11px] font-semibold text-primary shrink-0">
                        Xem bộ sưu tập →
                      </span>
                    )}
                  </div>
                </div>
              </TenantThemeScope>
            </div>

            {/* Storefront Discovery (Khám phá) Customization */}
            <div className="pt-4 border-t border-border-subtle space-y-4">
              <div>
                <h3 className="text-sm font-semibold text-ink">Nội dung trang Khám phá &amp; Storefront</h3>
                <p className="text-xs text-ink-muted">
                  Tùy chỉnh câu chữ và ảnh bìa hiển thị riêng cho cửa hàng của bạn thay cho nội dung mặc định.
                </p>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <FormField label="Dòng phụ dưới logo (Tagline)">
                  <Input
                    value={tagline}
                    onChange={(e) => setTagline(e.target.value)}
                    placeholder="VD: Áo dài cưới & Dạ hội thiết kế"
                  />
                </FormField>
                <FormField label="Thanh thông báo đầu trang (tùy chọn)">
                  <Input
                    value={announcement}
                    onChange={(e) => setAnnouncement(e.target.value)}
                    placeholder="VD: Miễn phí ship đơn từ 1.000.000đ · Mở cửa 9h–21h"
                  />
                </FormField>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                <FormField label="Nhãn nhỏ trên Hero (Khám phá)">
                  <Input
                    value={heroBadge}
                    onChange={(e) => setHeroBadge(e.target.value)}
                    placeholder={`VD: ${shop.name} · Bộ sưu tập Xuân Hè`}
                  />
                </FormField>
                <FormField label="Tiêu đề chính Hero (Khám phá)">
                  <Input
                    value={heroTitle}
                    onChange={(e) => setHeroTitle(e.target.value)}
                    placeholder="VD: Tôn vinh nét thanh lịch trong từng khoảnh khắc."
                  />
                </FormField>
              </div>

              <FormField label="Mô tả Hero (Khám phá)">
                <Input
                  value={heroSubtitle}
                  onChange={(e) => setHeroSubtitle(e.target.value)}
                  placeholder="VD: Chuyên áo dài cưới hỏi, đầm dự tiệc may đo & cho thuê theo ngày sự kiện."
                />
              </FormField>

              <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-border-default p-3.5 bg-surface-subtle/40">
                <div className="flex items-center gap-3">
                  {heroImageUrl ? (
                    <img
                      src={heroImageUrl}
                      alt="Ảnh bìa Hero"
                      className="w-20 h-14 rounded-lg object-cover border border-border-default shrink-0"
                    />
                  ) : (
                    <div className="w-20 h-14 rounded-lg border border-dashed border-border-default bg-surface flex items-center justify-center text-[11px] text-ink-muted shrink-0">
                      Chưa có ảnh
                    </div>
                  )}
                  <div>
                    <h4 className="text-xs font-semibold text-ink">Ảnh bìa / Lookbook trang Khám phá</h4>
                    <p className="text-[11px] text-ink-muted">
                      Hiển thị bên phải phần Hero trên trang Khám phá (khuyến nghị ảnh ngang 16:10 hoặc 4:3).
                    </p>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <input
                    ref={heroImageInputRef}
                    type="file"
                    accept="image/png,image/jpeg,image/webp"
                    className="hidden"
                    onChange={async (e) => {
                      const file = e.target.files?.[0];
                      e.target.value = '';
                      if (!file) return;
                      setIsUploadingHero(true);
                      try {
                        const uploadedUrl = await catalogApi.uploadMedia(shop.id, file);
                        setHeroImageUrl(uploadedUrl);
                        toast.success('Đã tải ảnh bìa lên', {
                          description: 'Bấm "Lưu cấu hình" để áp dụng ra Storefront.',
                        });
                      } catch (err) {
                        toast.error('Không thể tải ảnh bìa lên', {
                          description: err instanceof Error ? err.message : undefined,
                        });
                      } finally {
                        setIsUploadingHero(false);
                      }
                    }}
                  />
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    leftIcon={<ImagePlus className="w-3.5 h-3.5" />}
                    isLoading={isUploadingHero}
                    onClick={() => heroImageInputRef.current?.click()}
                  >
                    {heroImageUrl ? 'Đổi ảnh bìa' : 'Tải ảnh bìa'}
                  </Button>
                  {heroImageUrl && (
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      leftIcon={<Trash2 className="w-3.5 h-3.5" />}
                      onClick={() => setHeroImageUrl('')}
                    >
                      Xóa ảnh
                    </Button>
                  )}
                </div>
              </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label="Số điện thoại liên hệ">
                <Input
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="VD: 0901 234 567"
                />
              </FormField>
              <FormField label="Địa chỉ cửa hàng">
                <Input
                  value={address}
                  onChange={(e) => setAddress(e.target.value)}
                  placeholder="VD: 123 Lê Lợi, Q.1, TP.HCM"
                />
              </FormField>
            </div>

            <FormField label="Mô tả ngắn hiển thị trên Storefront">
              <textarea
                rows={2}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                placeholder="Giới thiệu phong cách, dịch vụ may đo, cho thuê của cửa hàng..."
                className="w-full rounded-lg border border-border-default bg-surface px-3 py-2 text-sm text-ink placeholder:text-ink-subtle focus:outline-none focus:ring-2 focus:ring-primary/20 focus:border-primary"
              />
            </FormField>

            <div className="pt-4 border-t border-border-subtle space-y-3">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
                Tài khoản ngân hàng nhận cọc 30% (hiển thị khi khách checkout)
              </h3>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                <FormField label="Tên ngân hàng">
                  <Input
                    value={bankName}
                    onChange={(e) => setBankName(e.target.value)}
                    placeholder="VD: Vietcombank / Techcombank"
                  />
                </FormField>
                <FormField label="Số tài khoản">
                  <Input
                    value={bankAccountNumber}
                    onChange={(e) => setBankAccountNumber(e.target.value)}
                    placeholder="0123456789"
                    className="font-mono"
                  />
                </FormField>
                <FormField label="Chủ tài khoản">
                  <Input
                    value={bankAccountName}
                    onChange={(e) => setBankAccountName(e.target.value)}
                    placeholder="VD: LE THU THAO"
                  />
                </FormField>
              </div>
            </div>
          </CardContent>
        </Card>
      )}

      {activeTab === 'ops' && (
        <Card>
          <CardContent className="p-5 sm:p-6 grid grid-cols-1 sm:grid-cols-2 gap-4">
            <FormField
              label="Thời gian đệm giặt ủi sau trả (giờ)"
              helperText="Mặc định 24 giờ. Hệ thống tự chặn lịch trùng trong khoảng này."
            >
              <Input
                type="number"
                min={0}
                max={168}
                value={bufferHours}
                onChange={(e) => setBufferHours(Math.max(0, Number(e.target.value) || 0))}
              />
            </FormField>
            <FormField
              label="Ân hạn trả trễ miễn phí (phút)"
              helperText="Mặc định 60 phút. Trả trong khoảng ân hạn gợi ý phí trễ = 0đ."
            >
              <Input
                type="number"
                min={0}
                max={720}
                value={graceMinutes}
                onChange={(e) => setGraceMinutes(Math.max(0, Number(e.target.value) || 0))}
              />
            </FormField>
            <FormField
              label="Hạn duyệt chứng từ chuyển khoản (giờ)"
              helperText="Mặc định 12 giờ. Quá hạn tự nhả kho để tránh khóa đồ ảo."
            >
              <Input
                type="number"
                min={1}
                max={72}
                value={verificationHoldHours}
                onChange={(e) => setVerificationHoldHours(Math.min(72, Math.max(1, Number(e.target.value) || 12)))}
              />
            </FormField>
            <FormField
              label="Hạn xác nhận đơn COD (giờ)"
              helperText="Mặc định 24 giờ. Đơn COD chưa xác nhận quá hạn sẽ tự trả kho."
            >
              <Input
                type="number"
                min={1}
                max={168}
                value={codConfirmationHours}
                onChange={(e) => setCodConfirmationHours(Math.min(168, Math.max(1, Number(e.target.value) || 24)))}
              />
            </FormField>
            <FormField
              label="Ngưỡng cảnh báo No-Show (giờ)"
              helperText="Mặc định 6 giờ sau giờ nhận đồ dự kiến. Hệ thống nhắc shop & khách khi chưa tới lấy."
            >
              <Input
                type="number"
                min={1}
                max={72}
                value={pickupNoShowHours}
                onChange={(e) => setPickupNoShowHours(Math.min(72, Math.max(1, Number(e.target.value) || 6)))}
              />
            </FormField>
            <FormField
              label="Thời hạn đổi trả đơn bán (ngày)"
              helperText="Mặc định 7 ngày từ lúc thanh toán/giao hàng (0 = không giới hạn)."
            >
              <Input
                type="number"
                min={0}
                max={90}
                value={saleReturnWindowDays}
                onChange={(e) => setSaleReturnWindowDays(Math.min(90, Math.max(0, Number(e.target.value) || 0)))}
              />
            </FormField>
            <FormField
              label="Thời lượng mỗi ca thử đồ"
              helperText="Dùng để chia lưới khung giờ trống trên Storefront."
            >
              <Select
                value={String(fittingSlotMinutes)}
                onChange={(e) => setFittingSlotMinutes(Number(e.target.value) || 30)}
                options={[
                  { value: '30', label: '30 phút / ca thử' },
                  { value: '45', label: '45 phút / ca thử' },
                  { value: '60', label: '60 phút / ca thử' },
                ]}
              />
            </FormField>
            <FormField
              label="Sức chứa phòng thử (số khách / khung giờ)"
              helperText="Mặc định 2 khách/ca. Hết chỗ tự khóa trên Storefront."
            >
              <Input
                type="number"
                min={1}
                max={100}
                value={fittingCapacity}
                onChange={(e) => setFittingCapacity(Math.max(1, Number(e.target.value) || 1))}
              />
            </FormField>
          </CardContent>
        </Card>
      )}

      {activeTab === 'delivery' && (
        <div className="space-y-4">
          <Card>
            <CardContent className="p-5 sm:p-6 grid grid-cols-1 sm:grid-cols-2 gap-4">
              <FormField label="Phí giao hàng nội thành mặc định">
                <MoneyInput value={shippingFee} onChange={setShippingFee} />
              </FormField>
              <FormField
                label="Ngưỡng đơn được miễn phí giao hàng"
                helperText="Để 0 nếu không áp dụng miễn phí giao hàng tự động."
              >
                <MoneyInput
                  value={freeShippingThreshold}
                  onChange={setFreeShippingThreshold}
                />
              </FormField>
            </CardContent>
          </Card>

          <Card>
            <CardContent className="p-5 sm:p-6 space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h3 className="text-sm font-semibold text-ink">Trợ lý AI Stylist (Storefront Chat)</h3>
                  <p className="text-xs text-ink-muted mt-0.5">
                    Tự động tư vấn trang phục theo dịp, ngân sách, ảnh mẫu và kiểm tra lịch trống thật. Hạn mức tháng: <strong className="font-mono text-ink">{aiMonthlyTurnLimit}</strong> lượt.
                  </p>
                </div>
                <Switch
                  checked={aiStylistEnabled}
                  onChange={(checked) => setAiStylistEnabled(checked)}
                />
              </div>
              <FormField
                label="Phong cách tư vấn & lưu ý riêng của shop"
                helperText="Tối đa 1000 ký tự. Ví dụ: Xưng em/chị thân thiện, nhấn mạnh miễn phí chỉnh số đo cơ bản."
              >
                <Textarea
                  value={aiStylistPersona}
                  onChange={(e) => setAiStylistPersona(e.target.value)}
                  maxLength={1000}
                  rows={3}
                  placeholder="Nhập hướng dẫn giọng điệu, chính sách ưu tiên hoặc lưu ý khi AI tư vấn khách..."
                />
              </FormField>
            </CardContent>
          </Card>

          {quota && (
            <Card>
              <CardContent className="p-5 sm:p-6 flex flex-wrap items-center justify-between gap-4">
                <div className="space-y-1">
                  <div className="flex items-center gap-2">
                    <h3 className="text-sm font-semibold text-ink">{quota.planName}</h3>
                    <Badge tone="primary" size="sm">
                      {quota.planCode}
                    </Badge>
                    <Badge tone="success" size="sm">
                      {quota.status}
                    </Badge>
                  </div>
                  <p className="text-xs text-ink-muted">
                    Hạn mức đang dùng: Sản phẩm{' '}
                    <strong className="font-mono text-ink">
                      {quota.productUsed}/{quota.productLimit}
                    </strong>{' '}
                    · Nhân sự{' '}
                    <strong className="font-mono text-ink">
                      {quota.staffUsed}/{quota.staffLimit}
                    </strong>
                  </p>
                </div>
              </CardContent>
            </Card>
          )}
        </div>
      )}
    </form>
  );
};
