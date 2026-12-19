import React, { useEffect, useMemo, useState } from 'react';
import { Link, useOutletContext, useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  Clock,
  Copy,
  ExternalLink,
  ShieldCheck,
  UserPlus,
} from 'lucide-react';
import { useAuth } from '@/domains/auth';
import {
  bookingApi,
  generateIdempotencyKey,
  rentalCartStore,
  type RentalCartItem,
  type RentalOrderDto,
} from '@/domains/rental';
import type { Shop } from '@/domains/tenant';
import { MoneySummaryList, type MoneySummaryItem } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  Checkbox,
  FormField,
  Input,
  Select,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatCountdownMs, formatDateTimeVi, formatVnd } from '@/shared/utils';
import { RENT_DRAFT_STORAGE_KEY, type RentCheckoutDraft } from '../catalog/RentVsBuyPanel';

function parseBankInfo(raw?: string | null): {
  bankName?: string;
  accountNumber?: string;
  accountName?: string;
} {
  if (!raw) return {};
  try {
    const parsed = JSON.parse(raw);
    return typeof parsed === 'object' && parsed !== null ? parsed : {};
  } catch {
    return {};
  }
}

export const RentCheckoutPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const [searchParams] = useSearchParams();
  const { user, isAuthenticated } = useAuth();
  const { toast } = useToast();

  const sourceCart = searchParams.get('source') === 'cart';

  const [rawDraft] = useState<RentCheckoutDraft | null>(() => {
    try {
      const raw = window.sessionStorage.getItem(RENT_DRAFT_STORAGE_KEY);
      return raw ? (JSON.parse(raw) as RentCheckoutDraft) : null;
    } catch {
      return null;
    }
  });
  const draft = rawDraft && rawDraft.shopSlug === shop.slug ? rawDraft : null;
  const [cartState] = useState(() => rentalCartStore.getState(shop.slug));

  const activeItems = useMemo<RentalCartItem[]>(() => {
    if (sourceCart && cartState && cartState.items.length > 0) {
      return cartState.items;
    }
    if (!sourceCart && draft) {
      return [
        {
          variantId: draft.variantId,
          productId: draft.productId,
          productTitle: draft.productTitle,
          variantLabel: draft.variantLabel,
          imageUrl: draft.imageUrl,
          quantity: draft.quantity,
          pickupAt: draft.pickupAt,
          returnDueAt: draft.returnDueAt,
          rentalDays: draft.rentalDays,
          unitRentalAmount: draft.unitRentalAmount,
          depositPerUnit: draft.depositPerUnit,
        },
      ];
    }
    return cartState?.items ?? [];
  }, [cartState, draft, sourceCart]);

  const [idempotencyKey] = useState(() => generateIdempotencyKey('sf-rent'));

  const [customerName, setCustomerName] = useState(() => user?.displayName || '');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState(() => user?.email || '');
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [returnMethod, setReturnMethod] = useState<'IN_STORE' | 'LOCAL_COLLECTION'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [alterationNote, setAlterationNote] = useState('');
  const [acceptedTerms, setAcceptedTerms] = useState(false);

  const [createdOrder, setCreatedOrder] = useState<RentalOrderDto | null>(null);
  const [transferProofRef, setTransferProofRef] = useState('');
  const [remainingMs, setRemainingMs] = useState<number>(15 * 60 * 1000);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (user) {
      setCustomerName((prev) => prev || user.displayName || '');
      setCustomerEmail((prev) => prev || user.email || '');
    }
  }, [user]);

  useEffect(() => {
    if (!createdOrder?.holdExpiresAt || createdOrder.holdStage !== 'AWAITING_TRANSFER') return;
    const target = new Date(createdOrder.holdExpiresAt).getTime();
    const tick = () => {
      setRemainingMs(Math.max(0, target - Date.now()));
    };
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [createdOrder]);

  const isBankBlocked = shop.bankConfigured === false;

  const draftSummaryItems = useMemo<MoneySummaryItem[]>(() => {
    if (activeItems.length === 0) return [];
    const rentalTotal = activeItems.reduce(
      (sum, item) => sum + item.unitRentalAmount * item.quantity,
      0
    );
    const totalQty = activeItems.reduce((sum, item) => sum + item.quantity, 0);
    const rentalDays = activeItems[0]?.rentalDays ?? 1;
    const baseShip = shop.shippingFee ?? 0;
    const shippingPreview =
      pickupMethod === 'LOCAL_DELIVERY'
        ? shop.freeShippingThreshold != null && rentalTotal >= shop.freeShippingThreshold
          ? 0
          : baseShip
        : 0;
    const advance30 = Math.round((rentalTotal + shippingPreview) * 0.3);
    const depositTotal = activeItems.reduce(
      (sum, item) => sum + item.depositPerUnit * item.quantity,
      0
    );
    return [
      {
        id: 'rental',
        label: `Tiền thuê (${rentalDays} ngày · ${totalQty} bộ)`,
        amount: rentalTotal,
      },
      ...(pickupMethod === 'LOCAL_DELIVERY'
        ? [
            {
              id: 'shipping',
              label: 'Phí giao hàng dự kiến',
              amount: shippingPreview,
              tone: 'muted' as const,
            },
          ]
        : []),
      {
        id: 'advance',
        label: 'Cọc đặt trước 30% giữ chỗ ngay',
        amount: advance30,
        tone: 'primary',
        isTotal: true,
        isDividerBefore: true,
      },
      {
        id: 'deposit',
        label: 'Tiền cọc thế chân khi nhận đồ',
        amount: depositTotal,
        tone: 'muted',
      },
    ];
  }, [activeItems, pickupMethod, shop.freeShippingThreshold, shop.shippingFee]);

  if (activeItems.length === 0 && !createdOrder) {
    return (
      <div className="max-w-2xl mx-auto px-4 py-16 text-center space-y-4">
        <h1 className="text-xl font-bold text-ink">Chưa có thông tin đơn thuê</h1>
        <p className="text-xs text-ink-muted">
          Hãy chọn trang phục và ngày sử dụng ở trang sản phẩm trước khi tiến hành giữ chỗ.
        </p>
        <Link to={`/shop/${shop.slug}/products`}>
          <Button variant="primary" size="sm">
            Xem bộ sưu tập
          </Button>
        </Link>
      </div>
    );
  }

  const handleCreateHold = async (e: React.FormEvent) => {
    e.preventDefault();
    if (activeItems.length === 0 || isBankBlocked) return;
    setErrorMsg(null);
    if (!customerName.trim() || !customerPhone.trim()) {
      setErrorMsg('Vui lòng nhập đầy đủ họ tên và số điện thoại.');
      return;
    }
    if (pickupMethod === 'LOCAL_DELIVERY' && !deliveryAddress.trim()) {
      setErrorMsg('Vui lòng nhập địa chỉ giao hàng.');
      return;
    }
    if (!acceptedTerms) {
      setErrorMsg('Vui lòng đồng ý với chính sách thuê và tiền cọc trước khi giữ chỗ.');
      return;
    }

    setIsSubmitting(true);
    try {
      const order = await bookingApi.createStorefrontOrder(
        shop.slug,
        {
          customerName: customerName.trim(),
          customerPhone: customerPhone.trim(),
          customerEmail: customerEmail.trim() || undefined,
          pickupAt: activeItems[0].pickupAt,
          returnDueAt: activeItems[0].returnDueAt,
          pickupMethod,
          returnMethod,
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          alterationNote: alterationNote.trim() || undefined,
          acceptedTerms: true,
          items: activeItems.map((i) => ({ variantId: i.variantId, quantity: i.quantity })),
        },
        idempotencyKey
      );
      setCreatedOrder(order);
      if (sourceCart || !draft) {
        rentalCartStore.clear(shop.slug);
      }
      try {
        window.sessionStorage.removeItem(RENT_DRAFT_STORAGE_KEY);
      } catch {
        // ignore
      }
      toast.success(`Đã giữ chỗ đơn ${order.publicCode} trong 15 phút`);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể tạo đơn giữ chỗ.');
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReportTransfer = async () => {
    if (!createdOrder || remainingMs <= 0) return;
    setIsSubmitting(true);
    setErrorMsg(null);
    try {
      const updated = isAuthenticated
        ? await bookingApi.reportTransfer(createdOrder.id, transferProofRef.trim() || undefined)
        : await bookingApi.reportPublicTransfer(shop.slug, createdOrder.publicCode, {
            customerPhone: customerPhone.trim() || undefined,
            trackingToken: createdOrder.trackingToken || undefined,
            transferProofRef: transferProofRef.trim() || undefined,
          });
      setCreatedOrder(updated);
      toast.success('Đã ghi nhận báo chuyển khoản');
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể gửi báo chuyển khoản.');
    } finally {
      setIsSubmitting(false);
    }
  };

  const copyText = (text: string, label: string) => {
    navigator.clipboard?.writeText(text).then(() => {
      toast.success(`Đã sao chép ${label}`);
    });
  };

  const bank = parseBankInfo(createdOrder?.bankAccountInfo);
  const trackPath = createdOrder
    ? `/shop/${shop.slug}/track?code=${encodeURIComponent(createdOrder.publicCode)}${
        createdOrder.trackingToken
          ? `&token=${encodeURIComponent(createdOrder.trackingToken)}`
          : ''
      }`
    : '';

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link
        to={`/shop/${shop.slug}/products`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Quay lại cửa hàng {shop.name}
      </Link>

      {!createdOrder && activeItems.length > 0 ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <Card className="lg:col-span-7">
            <CardContent className="p-5 sm:p-6">
              <h1 className="font-display text-2xl font-bold text-ink mb-1">
                Xác nhận đặt giữ chỗ thuê đồ
              </h1>
              <p className="text-xs text-ink-muted mb-5">
                Không cần đăng nhập — điền thông tin liên hệ và giữ chỗ 15 phút để chuyển khoản cọc 30%.
              </p>

              {!isAuthenticated && (
                <div className="mb-4 p-3 rounded-xl bg-surface-subtle border border-border-default flex flex-wrap items-center justify-between gap-2 text-xs">
                  <span className="text-ink-muted">
                    Đã có tài khoản DịpXinh? Đăng nhập để tự điền thông tin & lưu lịch sử đơn.
                  </span>
                  <Link
                    to={`/login?redirect=${encodeURIComponent(
                      `/shop/${shop.slug}/checkout/rent${sourceCart ? '?source=cart' : ''}`
                    )}`}
                    className="font-semibold text-primary hover:underline shrink-0"
                  >
                    Đăng nhập ngay
                  </Link>
                </div>
              )}

              {isBankBlocked && (
                <div className="mb-4 p-3.5 rounded-xl bg-status-warning-soft border border-status-warning-border flex items-start gap-2.5 text-xs text-status-warning-text">
                  <AlertTriangle className="w-4 h-4 shrink-0 mt-0.5" />
                  <span>
                    Cửa hàng chưa cấu hình tài khoản ngân hàng nhận cọc online. Vui lòng liên hệ hotline{' '}
                    <strong>{shop.phone || 'của cửa hàng'}</strong> hoặc đặt lịch hẹn thử đồ tại quầy.
                  </span>
                </div>
              )}

              <form onSubmit={handleCreateHold} className="space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <FormField label="Họ và tên" required>
                    <Input
                      value={customerName}
                      onChange={(e) => setCustomerName(e.target.value)}
                      autoComplete="name"
                      placeholder="Nguyễn Thu Trang"
                      required
                    />
                  </FormField>
                  <FormField label="Số điện thoại" required>
                    <Input
                      type="tel"
                      inputMode="tel"
                      value={customerPhone}
                      onChange={(e) => setCustomerPhone(e.target.value)}
                      autoComplete="tel"
                      placeholder="0901 234 567"
                      required
                    />
                  </FormField>
                </div>

                <FormField
                  label="Email nhận mã tra cứu đơn (tùy chọn)"
                  helperText="Nhận bản sao mã đơn và đường dẫn theo dõi qua email."
                >
                  <Input
                    type="email"
                    inputMode="email"
                    value={customerEmail}
                    onChange={(e) => setCustomerEmail(e.target.value)}
                    autoComplete="email"
                    placeholder="khachhang@example.com"
                  />
                </FormField>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <FormField label="Hình thức nhận đồ">
                    <Select
                      value={pickupMethod}
                      onChange={(e) =>
                        setPickupMethod(e.target.value as 'IN_STORE' | 'LOCAL_DELIVERY')
                      }
                      options={[
                        { value: 'IN_STORE', label: 'Nhận trực tiếp tại cửa hàng (Miễn phí)' },
                        { value: 'LOCAL_DELIVERY', label: 'Giao tận nơi nội thành' },
                      ]}
                    />
                  </FormField>
                  <FormField label="Hình thức trả đồ">
                    <Select
                      value={returnMethod}
                      onChange={(e) =>
                        setReturnMethod(e.target.value as 'IN_STORE' | 'LOCAL_COLLECTION')
                      }
                      options={[
                        { value: 'IN_STORE', label: 'Trả trực tiếp tại cửa hàng' },
                        { value: 'LOCAL_COLLECTION', label: 'Hẹn thu hồi tận nơi' },
                      ]}
                    />
                  </FormField>
                </div>

                {pickupMethod === 'LOCAL_DELIVERY' && (
                  <FormField label="Địa chỉ nhận hàng" required>
                    <Input
                      value={deliveryAddress}
                      onChange={(e) => setDeliveryAddress(e.target.value)}
                      autoComplete="street-address"
                      placeholder="Số nhà, đường, phường/xã, quận/huyện..."
                      required
                    />
                  </FormField>
                )}

                <FormField label="Ghi chú số đo / yêu cầu sửa nhẹ (nếu có)">
                  <Textarea
                    rows={2}
                    value={alterationNote}
                    onChange={(e) => setAlterationNote(e.target.value)}
                    placeholder="VD: Chiều cao 1m62, nặng 50kg, cần lên lai nhẹ..."
                  />
                </FormField>

                <div className="p-3.5 rounded-xl bg-surface-subtle border border-border-default">
                  <Checkbox
                    checked={acceptedTerms}
                    onChange={setAcceptedTerms}
                    label="Tôi đồng ý với chính sách thuê trang phục, đặt cọc giữ chỗ 30%, cọc thế chân 100% khi nhận đồ và quy định phụ phí trả trễ/hư hỏng của cửa hàng."
                  />
                </div>

                {errorMsg && (
                  <p
                    role="alert"
                    className="text-xs text-status-danger-text bg-status-danger-soft border border-status-danger-border rounded-lg p-3"
                  >
                    {errorMsg}
                  </p>
                )}

                <Button
                  type="submit"
                  variant="primary"
                  size="lg"
                  className="w-full"
                  isLoading={isSubmitting}
                  disabled={isBankBlocked || !acceptedTerms}
                >
                  Giữ chỗ & Chuyển khoản cọc 30%
                </Button>
              </form>
            </CardContent>
          </Card>

          <div className="lg:col-span-5 space-y-4">
            <Card>
              <CardContent className="p-5 space-y-3 text-xs">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Trang phục đã chọn ({activeItems.reduce((s, i) => s + i.quantity, 0)} bộ)
                </span>
                <ul className="divide-y divide-border-subtle">
                  {activeItems.map((item) => (
                    <li key={item.variantId} className="py-2 first:pt-0 last:pb-0 space-y-0.5">
                      <div className="flex items-start justify-between gap-2">
                        <p className="text-sm font-semibold text-ink">{item.productTitle}</p>
                        <span className="font-mono font-semibold text-ink tabular-nums shrink-0">
                          {formatVnd(item.unitRentalAmount * item.quantity)}
                        </span>
                      </div>
                      <p className="text-ink-muted">
                        {item.variantLabel} · SL: <strong className="font-mono">×{item.quantity}</strong>
                      </p>
                    </li>
                  ))}
                </ul>
                <div className="pt-2 border-t border-border-subtle space-y-1 font-mono text-ink-muted">
                  <p>Nhận: {formatDateTimeVi(activeItems[0].pickupAt)}</p>
                  <p>Trả: {formatDateTimeVi(activeItems[0].returnDueAt)}</p>
                </div>
              </CardContent>
            </Card>

            <MoneySummaryList title="Chi tiết thanh toán" items={draftSummaryItems} />
          </div>
        </div>
      ) : createdOrder ? (
        <Card>
          <CardContent className="p-6 sm:p-8 space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <span className="text-xs font-mono font-semibold text-primary block">
                  MÃ ĐƠN: {createdOrder.publicCode}
                </span>
                <h1 className="font-display text-2xl font-bold text-ink mt-1">
                  {createdOrder.holdStage === 'AWAITING_VERIFICATION'
                    ? 'Đã ghi nhận báo chuyển khoản'
                    : 'Đang giữ chỗ — Vui lòng chuyển khoản cọc 30%'}
                </h1>
              </div>

              {createdOrder.holdStage === 'AWAITING_TRANSFER' ? (
                <Badge tone="warning" size="md">
                  <Clock className="w-3.5 h-3.5 mr-1" />
                  Còn {formatCountdownMs(remainingMs)}
                </Badge>
              ) : (
                <Badge tone="info" size="md" withDot>
                  Chờ cửa hàng đối soát sao kê
                </Badge>
              )}
            </div>

            {createdOrder.holdStage === 'AWAITING_VERIFICATION' ? (
              <div className="p-5 rounded-xl bg-status-info-soft border border-status-info-border space-y-3">
                <div className="flex items-center gap-2 text-sm font-semibold text-status-info-text">
                  <CheckCircle2 className="w-5 h-5" />
                  Đã ghi nhận báo chuyển khoản — Cửa hàng đang đối soát sao kê để xác nhận đơn của bạn.
                </div>
                <p className="text-xs text-ink-muted">
                  Lưu lại đường dẫn tra cứu bên dưới để kiểm tra trạng thái xác nhận đơn và lịch sử tiền cọc bất cứ lúc nào.
                </p>
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                <div className="p-5 rounded-xl border border-border-default bg-surface-subtle space-y-3 text-xs">
                  <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted flex items-center gap-1.5">
                    <ShieldCheck className="w-4 h-4 text-primary" />
                    Thông tin chuyển khoản cọc 30%
                  </h2>
                  <p className="text-xl font-bold font-mono text-primary">
                    {formatVnd(createdOrder.advanceRequired)}
                  </p>
                  <div className="space-y-2 pt-1">
                    <p>
                      Ngân hàng: <strong>{bank.bankName || 'Theo thông tin tại quầy'}</strong>
                    </p>
                    <p>
                      Chủ tài khoản: <strong>{bank.accountName || shop.name}</strong>
                    </p>
                    <div className="flex items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        STK: <strong className="font-mono">{bank.accountNumber || 'Liên hệ hotline'}</strong>
                      </span>
                      {bank.accountNumber && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          leftIcon={<Copy className="w-3.5 h-3.5" />}
                          onClick={() => copyText(bank.accountNumber!, 'số tài khoản')}
                        >
                          Copy
                        </Button>
                      )}
                    </div>
                    <div className="flex items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        Nội dung CK: <strong className="font-mono text-primary">{createdOrder.publicCode}</strong>
                      </span>
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        leftIcon={<Copy className="w-3.5 h-3.5" />}
                        onClick={() => copyText(createdOrder.publicCode, 'nội dung CK')}
                      >
                        Copy
                      </Button>
                    </div>
                  </div>
                </div>

                <div className="space-y-4">
                  <FormField
                    label="Mã giao dịch / Nội dung tham chiếu (tùy chọn)"
                    helperText="Giúp nhân viên đối soát sao kê nhanh hơn."
                  >
                    <Input
                      value={transferProofRef}
                      onChange={(e) => setTransferProofRef(e.target.value)}
                      placeholder="VD: VCB 981234..."
                    />
                  </FormField>

                  {errorMsg && (
                    <p role="alert" className="text-xs text-status-danger-text">
                      {errorMsg}
                    </p>
                  )}

                  <Button
                    variant="primary"
                    size="lg"
                    className="w-full"
                    isLoading={isSubmitting}
                    disabled={remainingMs <= 0}
                    onClick={handleReportTransfer}
                  >
                    {remainingMs <= 0 ? 'Đã hết thời gian giữ chỗ' : 'Tôi Đã Chuyển Khoản'}
                  </Button>
                </div>
              </div>
            )}

            <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="space-y-0.5">
                  <p className="text-xs font-semibold text-ink">Link tra cứu đơn hàng của bạn</p>
                  <p className="text-[11px] text-ink-muted">
                    Đánh dấu link này hoặc dùng Mã đơn <strong className="font-mono">{createdOrder.publicCode}</strong> + SĐT để tra cứu lại sau.
                  </p>
                </div>
                <div className="flex flex-wrap gap-2">
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    leftIcon={<Copy className="w-3.5 h-3.5" />}
                    onClick={() =>
                      copyText(`${window.location.origin}${trackPath}`, 'đường dẫn tra cứu')
                    }
                  >
                    Sao chép link
                  </Button>
                  <Link to={trackPath}>
                    <Button
                      variant="primary"
                      size="sm"
                      leftIcon={<ExternalLink className="w-3.5 h-3.5" />}
                    >
                      Mở trang tra cứu
                    </Button>
                  </Link>
                </div>
              </div>
            </div>

            {!isAuthenticated && (
              <div className="p-4 rounded-xl bg-primary-soft/60 border border-primary/20 flex flex-wrap items-center justify-between gap-3">
                <div className="space-y-0.5">
                  <p className="text-xs font-semibold text-ink flex items-center gap-1.5">
                    <UserPlus className="w-4 h-4 text-primary" />
                    Tạo tài khoản DịpXinh miễn phí
                  </p>
                  <p className="text-[11px] text-ink-muted">
                    Dùng đúng SĐT hoặc Email vừa đặt để gom tất cả đơn thuê/mua vào mục Đơn của tôi.
                  </p>
                </div>
                <Link to={`/register?redirect=${encodeURIComponent(trackPath)}`}>
                  <Button variant="outline" size="sm">
                    Tạo tài khoản
                  </Button>
                </Link>
              </div>
            )}
          </CardContent>
        </Card>
      ) : null}
    </div>
  );
};
