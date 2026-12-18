import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { Link, useOutletContext, useSearchParams } from 'react-router-dom';
import {
  ArrowLeft,
  Calendar,
  CheckCircle2,
  Clock,
  MapPin,
  Phone,
  Sparkles,
} from 'lucide-react';
import { catalogApi, type ProductDto } from '@/domains/catalog';
import {
  ApiClientError,
  fittingApi,
  type FittingAppointmentDto,
  type FittingSlotDto,
  type FittingSlotsDayDto,
} from '@/domains/rental';
import type { Shop } from '@/domains/tenant';
import {
  Badge,
  Button,
  Card,
  CardContent,
  Checkbox,
  FormField,
  Input,
  LoadingState,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatDateVi, formatTimeVi } from '@/shared/utils';

function toLocalIsoDate(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

function getNext14Days(): Array<{ iso: string; weekday: string; dayMonth: string }> {
  const result: Array<{ iso: string; weekday: string; dayMonth: string }> = [];
  const base = new Date();
  const weekdays = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
  for (let i = 0; i < 14; i++) {
    const d = new Date(base.getTime() + i * 24 * 3600 * 1000);
    const iso = toLocalIsoDate(d);
    const pad = (n: number) => String(n).padStart(2, '0');
    result.push({
      iso,
      weekday: i === 0 ? 'Hôm nay' : i === 1 ? 'Ngày mai' : weekdays[d.getDay()],
      dayMonth: `${pad(d.getDate())}/${pad(d.getMonth() + 1)}`,
    });
  }
  return result;
}

export const FittingBookingPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const [searchParams] = useSearchParams();
  const { toast } = useToast();

  const days = useMemo(() => getNext14Days(), []);
  const [selectedDate, setSelectedDate] = useState<string>(() => days[0].iso);
  const [slotsData, setSlotsData] = useState<FittingSlotsDayDto | null>(null);
  const [isLoadingSlots, setIsLoadingSlots] = useState(true);
  const [selectedSlot, setSelectedSlot] = useState<FittingSlotDto | null>(null);

  const [products, setProducts] = useState<ProductDto[]>([]);
  const [selectedVariantIds, setSelectedVariantIds] = useState<string[]>(() => {
    const pre = searchParams.get('variantId');
    return pre ? [pre] : [];
  });

  const [customerName, setCustomerName] = useState('');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState('');
  const [notes, setNotes] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [bookedConfirmation, setBookedConfirmation] = useState<FittingAppointmentDto | null>(null);

  const loadSlots = useCallback(
    async (signal?: AbortSignal) => {
      setIsLoadingSlots(true);
      try {
        const data = await fittingApi.getStorefrontSlots(shop.slug, selectedDate, signal);
        setSlotsData(data);
      } catch (err) {
        if (err instanceof DOMException && err.name === 'AbortError') return;
        toast.error('Không thể tải khung giờ thử đồ', {
          description: err instanceof Error ? err.message : undefined,
        });
      } finally {
        if (!signal?.aborted) {
          setIsLoadingSlots(false);
        }
      }
    },
    [selectedDate, shop.slug, toast]
  );

  useEffect(() => {
    const controller = new AbortController();
    setSelectedSlot(null);
    loadSlots(controller.signal);
    return () => controller.abort();
  }, [loadSlots]);

  useEffect(() => {
    const pre = searchParams.get('variantId');
    setSelectedVariantIds(pre ? [pre] : []);
  }, [searchParams, shop.slug]);

  useEffect(() => {
    catalogApi
      .getStorefrontProducts(shop.slug)
      .then(setProducts)
      .catch(() => setProducts([]));
  }, [shop.slug]);

  const variantChoices = useMemo(
    () =>
      products.flatMap((p) =>
        p.variants.map((v) => ({
          id: v.id,
          label: `${p.title} — Size ${v.sizeLabel || 'Free'} (${v.colorLabel || 'Mặc định'})`,
        }))
      ),
    [products]
  );

  const toggleVariant = (variantId: string, checked: boolean) => {
    setSelectedVariantIds((prev) =>
      checked
        ? prev.includes(variantId)
          ? prev
          : [...prev, variantId]
        : prev.filter((id) => id !== variantId)
    );
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!selectedSlot) {
      setErrorMsg('Vui lòng chọn một khung giờ thử đồ còn trống.');
      return;
    }
    if (!customerName.trim() || !customerPhone.trim()) {
      setErrorMsg('Vui lòng nhập họ tên và số điện thoại.');
      return;
    }

    setIsSubmitting(true);
    try {
      const result = await fittingApi.bookStorefrontFitting(shop.slug, {
        startsAt: selectedSlot.startsAt,
        customerName: customerName.trim(),
        customerPhone: customerPhone.trim(),
        customerEmail: customerEmail.trim() || undefined,
        variantIds: selectedVariantIds,
        notes: notes.trim() || undefined,
      });
      setBookedConfirmation(result);
      toast.success('Đặt lịch hẹn thử đồ thành công!');
    } catch (err) {
      if (err instanceof ApiClientError && err.status === 409) {
        setErrorMsg(err.message || 'Khung giờ vừa kín chỗ, vui lòng chọn khung giờ khác.');
        setSelectedSlot(null);
        loadSlots();
      } else if (err instanceof ApiClientError && err.status === 429) {
        setErrorMsg(err.message || 'Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút.');
      } else {
        setErrorMsg(err instanceof Error ? err.message : 'Không thể đặt lịch hẹn thử đồ.');
      }
    } finally {
      setIsSubmitting(false);
    }
  };

  if (bookedConfirmation) {
    return (
      <div className="max-w-2xl mx-auto px-4 sm:px-6 py-10 space-y-6">
        <Card>
          <CardContent className="p-6 sm:p-8 space-y-5">
            <div className="flex items-center gap-3">
              <div className="w-11 h-11 rounded-full bg-status-success-soft flex items-center justify-center text-status-success shrink-0">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div>
                <Badge tone="success" size="sm">
                  Đã giữ chỗ phòng thử
                </Badge>
                <h1 className="font-display text-2xl font-bold text-ink mt-1">
                  Hẹn Thử Đồ Thành Công
                </h1>
              </div>
            </div>

            <div className="p-4 rounded-xl border border-border-default bg-surface-subtle/60 space-y-2 text-xs">
              <p>
                <strong>Khách hàng:</strong> {bookedConfirmation.customer?.contactName} (
                <span className="font-mono">{bookedConfirmation.customer?.contactPhone}</span>)
              </p>
              <p className="flex items-center gap-1.5">
                <Calendar className="w-3.5 h-3.5 text-primary" />
                <strong>Ngày:</strong> {formatDateVi(bookedConfirmation.startsAt)}
              </p>
              <p className="flex items-center gap-1.5">
                <Clock className="w-3.5 h-3.5 text-primary" />
                <strong>Khung giờ:</strong>{' '}
                <span className="font-mono font-semibold text-primary">
                  {formatTimeVi(bookedConfirmation.startsAt)} –{' '}
                  {formatTimeVi(bookedConfirmation.endsAt)}
                </span>
              </p>
              <p className="flex items-center gap-1.5">
                <MapPin className="w-3.5 h-3.5 text-ink-muted" />
                <span>{shop.address}</span>
              </p>
              <p className="flex items-center gap-1.5">
                <Phone className="w-3.5 h-3.5 text-ink-muted" />
                <span>Hotline: {shop.phone}</span>
              </p>
            </div>

            {bookedConfirmation.items.length > 0 && (
              <div className="space-y-1.5 text-xs">
                <span className="font-semibold uppercase tracking-wider text-ink-muted block text-[11px]">
                  Mẫu đăng ký thử ({bookedConfirmation.items.length})
                </span>
                <ul className="list-disc pl-5 space-y-1 text-ink">
                  {bookedConfirmation.items.map((item) => (
                    <li key={item.variantId}>
                      {item.productTitle} — Size {item.sizeLabel || 'Free'} (
                      {item.colorLabel || 'Mặc định'})
                    </li>
                  ))}
                </ul>
              </div>
            )}

            <div className="flex flex-wrap gap-2.5 pt-2">
              <Link to={`/shop/${shop.slug}/products`}>
                <Button variant="primary" size="sm">
                  Xem thêm mẫu trang phục
                </Button>
              </Link>
              <Button
                variant="outline"
                size="sm"
                onClick={() => {
                  setBookedConfirmation(null);
                  loadSlots();
                }}
              >
                Đặt thêm lịch khác
              </Button>
            </div>
          </CardContent>
        </Card>
      </div>
    );
  }

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link
        to={`/shop/${shop.slug}`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Quay lại {shop.name}
      </Link>

      <div className="space-y-1.5">
        <span className="inline-flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wider text-primary">
          <Sparkles className="w-3.5 h-3.5" />
          Đặt lịch không cần tài khoản
        </span>
        <h1 className="font-display text-2xl sm:text-3xl font-bold text-ink">
          Đặt Lịch Hẹn Thử Đồ Tại Cửa Hàng
        </h1>
        <p className="text-xs sm:text-sm text-ink-muted">
          Chọn ngày và khung giờ còn trống theo sức chứa phòng thử. Lịch hẹn giữ phòng thử cho bạn, không giữ trước tồn kho thuê.
        </p>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
        {/* Left: Date Strip & SlotGrid */}
        <Card className="lg:col-span-7">
          <CardContent className="p-5 space-y-5">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
                1. Chọn ngày thử đồ
              </h2>
              <input
                type="date"
                aria-label="Chọn ngày khác"
                min={days[0].iso}
                value={selectedDate}
                onChange={(e) => e.target.value && setSelectedDate(e.target.value)}
                className="h-8 px-2.5 rounded-lg border border-border-default bg-surface text-xs font-mono text-ink"
              />
            </div>

            <div className="flex gap-2 overflow-x-auto pb-1">
              {days.map((d) => {
                const active = d.iso === selectedDate;
                return (
                  <button
                    key={d.iso}
                    type="button"
                    onClick={() => setSelectedDate(d.iso)}
                    className={`px-3 py-2 rounded-xl border text-center shrink-0 transition-colors cursor-pointer min-w-[74px] ${
                      active
                        ? 'border-primary bg-primary text-primary-foreground'
                        : 'border-border-default bg-surface hover:bg-surface-subtle text-ink'
                    }`}
                  >
                    <span className="block text-[10px] font-medium opacity-85">{d.weekday}</span>
                    <span className="block font-mono text-xs font-bold mt-0.5">{d.dayMonth}</span>
                  </button>
                );
              })}
            </div>

            <div className="space-y-2.5 pt-2 border-t border-border-subtle">
              <div className="flex items-center justify-between text-xs">
                <h2 className="font-semibold uppercase tracking-wider text-ink-muted">
                  2. Chọn khung giờ trống ({slotsData?.slotMinutes || 30} phút/ca)
                </h2>
                {slotsData && (
                  <span className="text-[11px] text-ink-muted">
                    Sức chứa: {slotsData.capacity} khách/khung
                  </span>
                )}
              </div>

              {isLoadingSlots ? (
                <LoadingState message="Đang tải khung giờ trống..." />
              ) : !slotsData || slotsData.slots.length === 0 ? (
                <p className="text-xs text-ink-muted py-6 text-center">
                  Không có khung giờ mở cửa cho ngày này.
                </p>
              ) : (
                <div
                  role="radiogroup"
                  aria-label="Khung giờ thử đồ"
                  className="grid grid-cols-2 sm:grid-cols-3 gap-2.5"
                >
                  {slotsData.slots.map((slot) => {
                    const isSelected = selectedSlot?.startsAt === slot.startsAt;
                    return (
                      <button
                        key={slot.startsAt}
                        type="button"
                        role="radio"
                        aria-checked={isSelected}
                        disabled={!slot.isAvailable}
                        onClick={() => setSelectedSlot(slot)}
                        className={`p-3 rounded-xl border text-left transition-colors ${
                          !slot.isAvailable
                            ? 'border-border-subtle bg-surface-subtle/60 text-ink-subtle cursor-not-allowed opacity-65'
                            : isSelected
                              ? 'border-primary bg-primary-soft text-primary ring-2 ring-primary/30 cursor-pointer'
                              : 'border-border-default bg-surface hover:border-primary/40 text-ink cursor-pointer'
                        }`}
                      >
                        <span className="block font-mono text-xs font-bold">{slot.label}</span>
                        <span className="block text-[11px] mt-0.5">
                          {slot.isPast
                            ? 'Đã qua giờ'
                            : slot.remainingSeats === 0
                              ? 'Đã kín chỗ'
                              : `Còn ${slot.remainingSeats} chỗ`}
                        </span>
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          </CardContent>
        </Card>

        {/* Right: Quick 30s Form */}
        <Card className="lg:col-span-5">
          <CardContent className="p-5 sm:p-6">
            <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted mb-4">
              3. Thông tin khách hẹn thử
            </h2>

            <form onSubmit={handleSubmit} className="space-y-4">
              <FormField label="Họ và tên" required>
                <Input
                  value={customerName}
                  onChange={(e) => setCustomerName(e.target.value)}
                  autoComplete="name"
                  placeholder="VD: Nguyễn Minh Anh"
                  required
                />
              </FormField>

              <FormField label="Số điện thoại" required>
                <Input
                  type="tel"
                  value={customerPhone}
                  onChange={(e) => setCustomerPhone(e.target.value)}
                  autoComplete="tel"
                  placeholder="0901 234 567"
                  required
                />
              </FormField>

              <FormField label="Email (tùy chọn)">
                <Input
                  type="email"
                  value={customerEmail}
                  onChange={(e) => setCustomerEmail(e.target.value)}
                  autoComplete="email"
                  placeholder="email@example.com"
                />
              </FormField>

              {variantChoices.length > 0 && (
                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">
                    Mẫu muốn thử (tùy chọn)
                  </span>
                  <div className="max-h-40 overflow-y-auto space-y-1.5 p-2.5 rounded-xl border border-border-default bg-surface-subtle/40">
                    {variantChoices.map((v) => (
                      <Checkbox
                        key={v.id}
                        checked={selectedVariantIds.includes(v.id)}
                        onChange={(checked) => toggleVariant(v.id, checked)}
                        label={v.label}
                      />
                    ))}
                  </div>
                </div>
              )}

              <FormField label="Ghi chú số đo / dịp mặc">
                <Textarea
                  rows={2}
                  value={notes}
                  onChange={(e) => setNotes(e.target.value)}
                  placeholder="VD: Mặc đi tiệc cưới cuối tháng, cao 1m60..."
                />
              </FormField>

              {errorMsg && (
                <p role="alert" className="text-xs text-status-danger-text bg-status-danger-soft border border-status-danger-border rounded-lg p-3">
                  {errorMsg}
                </p>
              )}

              <Button
                type="submit"
                variant="primary"
                size="lg"
                className="w-full"
                isLoading={isSubmitting}
              >
                {selectedSlot
                  ? `Đặt lịch thử ${selectedSlot.label}`
                  : 'Chọn khung giờ & Đặt lịch'}
              </Button>
            </form>
          </CardContent>
        </Card>
      </div>
    </div>
  );
};
