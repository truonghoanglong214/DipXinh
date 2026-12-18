import React, { useEffect, useRef, useState } from 'react';
import { useOutletContext } from 'react-router-dom';
import { ImagePlus, Save, Trash2 } from 'lucide-react';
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

  const [activeTab, setActiveTab] = useState<'brand' | 'ops' | 'delivery'>('brand');
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [isSaving, setIsSaving] = useState(false);
  const [isUploadingLogo, setIsUploadingLogo] = useState(false);
  const [quota, setQuota] = useState<SubscriptionQuotaSummary | null>(null);

  const [storeEnabled, setStoreEnabled] = useState(true);
  const [accentColor, setAccentColor] = useState('#713F4B');
  const [logoUrl, setLogoUrl] = useState('');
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
  const [fittingSlotMinutes, setFittingSlotMinutes] = useState(30);
  const [fittingCapacity, setFittingCapacity] = useState(2);
  const [fittingBufferMinutes, setFittingBufferMinutes] = useState(0);
  const [shippingFee, setShippingFee] = useState(0);
  const [freeShippingThreshold, setFreeShippingThreshold] = useState(0);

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
        setFittingSlotMinutes(fitting.slotMinutes ?? 30);
        setFittingCapacity(fitting.capacity ?? 2);
        setFittingBufferMinutes(fitting.bufferMinutes ?? 0);
        setShippingFee(settings.shippingFee ?? 0);
        setFreeShippingThreshold(settings.freeShippingThreshold ?? 0);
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
          shippingFee,
          freeShippingThreshold: freeShippingThreshold > 0 ? freeShippingThreshold : null,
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
          <Button
            type="submit"
            variant="primary"
            size="sm"
            leftIcon={<Save className="w-4 h-4" />}
            isLoading={isSaving}
          >
            Lưu cấu hình
          </Button>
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
