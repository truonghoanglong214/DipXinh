import React, { useEffect, useMemo, useState } from 'react';
import { Link, useOutletContext, useParams } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  Clock,
  Copy,
  ExternalLink,
  ShieldCheck,
  ShoppingBag,
  UserPlus,
} from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { generateIdempotencyKey } from '@/domains/rental';
import {
  SALE_CART_UPDATED_EVENT,
  SALE_STATUS_META,
  saleCartStore,
  salesApi,
  type SaleCartItem,
  type SaleOrderDto,
} from '@/domains/sales';
import type { Shop } from '@/domains/tenant';
import { MoneySummaryList } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  FormField,
  Input,
  SegmentedControl,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

function formatCountdown(targetIso?: string | null): string {
  if (!targetIso) return '30:00';
  const diff = Math.max(0, Math.floor((new Date(targetIso).getTime() - Date.now()) / 1000));
  const m = String(Math.floor(diff / 60)).padStart(2, '0');
  const s = String(diff % 60).padStart(2, '0');
  return `${m}:${s}`;
}

export const SaleCheckoutPage: React.FC = () => {
  const { slug } = useParams<{ slug: string }>();
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { user, isAuthenticated } = useAuth();
  const { toast } = useToast();

  const shopSlug = slug || shop.slug;
  const isBankConfigured = shop.bankConfigured !== false;

  const [cartItems, setCartItems] = useState<SaleCartItem[]>(() =>
    saleCartStore.getItems(shopSlug)
  );
  const [idempotencyKey] = useState(() => generateIdempotencyKey('sf-sale'));

  useEffect(() => {
    setCartItems(saleCartStore.getItems(shopSlug));
    const handleSync = (e: Event) => {
      const detail = (e as CustomEvent<{ shopSlug?: string }>).detail;
      if (!detail?.shopSlug || detail.shopSlug === shopSlug) {
        setCartItems(saleCartStore.getItems(shopSlug));
      }
    };
    window.addEventListener(SALE_CART_UPDATED_EVENT, handleSync);
    return () => window.removeEventListener(SALE_CART_UPDATED_EVENT, handleSync);
  }, [shopSlug]);

  const [customerName, setCustomerName] = useState(() => user?.displayName || '');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState(() => user?.email || '');
  const [paymentMethod, setPaymentMethod] = useState<'BANK_TRANSFER' | 'COD'>(() =>
    isBankConfigured ? 'BANK_TRANSFER' : 'COD'
  );
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [customerNote, setCustomerNote] = useState('');

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [createdOrder, setCreatedOrder] = useState<SaleOrderDto | null>(null);
  const [proofRef, setProofRef] = useState('');
  const [isReporting, setIsReporting] = useState(false);
  const [countdown, setCountdown] = useState('30:00');

  useEffect(() => {
    if (!isBankConfigured && paymentMethod === 'BANK_TRANSFER') {
      setPaymentMethod('COD');
    }
  }, [isBankConfigured, paymentMethod]);

  useEffect(() => {
    if (user) {
      setCustomerName((prev) => prev || user.displayName);
      setCustomerEmail((prev) => prev || user.email);
    }
  }, [user]);

  useEffect(() => {
    if (
      !createdOrder?.holdExpiresAt ||
      createdOrder.transferReportedAt ||
      createdOrder.paymentMethod === 'COD'
    ) {
      return;
    }
    setCountdown(formatCountdown(createdOrder.holdExpiresAt));
    const timer = window.setInterval(() => {
      setCountdown(formatCountdown(createdOrder.holdExpiresAt));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [createdOrder?.holdExpiresAt, createdOrder?.paymentMethod, createdOrder?.transferReportedAt]);

  const subtotal = useMemo(
    () => cartItems.reduce((sum, i) => sum + i.unitSalePrice * i.quantity, 0),
    [cartItems]
  );

  const shippingFeePreview = useMemo(() => {
    if (pickupMethod !== 'LOCAL_DELIVERY') return 0;
    const baseFee = shop.shippingFee ?? 0;
    if (shop.freeShippingThreshold != null && subtotal >= shop.freeShippingThreshold) {
      return 0;
    }
    return baseFee;
  }, [pickupMethod, shop.freeShippingThreshold, shop.shippingFee, subtotal]);

  const totalAmountPreview = subtotal + shippingFeePreview;

  const handleCheckout = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!customerName.trim() || !customerPhone.trim()) {
      toast.warning('Vui lòng nhập họ tên và số điện thoại người nhận');
      return;
    }
    if (pickupMethod === 'LOCAL_DELIVERY' && !deliveryAddress.trim()) {
      toast.warning('Vui lòng nhập địa chỉ giao hàng');
      return;
    }
    if (paymentMethod === 'BANK_TRANSFER' && !isBankConfigured) {
      toast.warning('Cửa hàng chưa cấu hình tài khoản ngân hàng, vui lòng chọn COD');
      return;
    }

    setIsSubmitting(true);
    try {
      const order = await salesApi.checkoutStorefrontSale(
        shopSlug,
        {
          customerName: customerName.trim(),
          customerPhone: customerPhone.trim(),
          customerEmail: customerEmail.trim() || undefined,
          paymentMethod,
          pickupMethod,
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          customerNote: customerNote.trim() || undefined,
          items: cartItems.map((i) => ({ variantId: i.variantId, quantity: i.quantity })),
        },
        idempotencyKey
      );
      saleCartStore.clear(shopSlug);
      setCreatedOrder(order);
      toast.success(
        order.paymentMethod === 'COD'
          ? `Đã ghi nhận đơn mua COD ${order.publicCode}`
          : `Đã tạo đơn mua ${order.publicCode} — giữ hàng 30 phút`
      );
    } catch (err) {
      toast.error('Không thể đặt mua hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReportTransfer = async () => {
    if (!createdOrder || countdown === '00:00') return;
    setIsReporting(true);
    try {
      const updated = isAuthenticated
        ? await salesApi.reportTransfer(createdOrder.id, proofRef.trim() || undefined)
        : await salesApi.reportPublicTransfer(shopSlug, createdOrder.publicCode, {
            customerPhone: customerPhone.trim() || undefined,
            trackingToken: createdOrder.trackingToken || undefined,
            transferProofRef: proofRef.trim() || undefined,
          });
      setCreatedOrder(updated);
      toast.success('Đã gửi xác nhận chuyển khoản cho cửa hàng');
    } catch (err) {
      toast.error('Không thể báo chuyển khoản', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsReporting(false);
    }
  };

  const copyText = (text: string, label: string) => {
    navigator.clipboard?.writeText(text).then(() => {
      toast.success(`Đã sao chép ${label}`);
    });
  };

  if (!createdOrder && cartItems.length === 0) {
    return (
      <div className="max-w-3xl mx-auto px-4 sm:px-6 py-10">
        <Card>
          <CardContent className="p-8 text-center space-y-3">
            <ShoppingBag className="w-8 h-8 text-ink-muted mx-auto" />
            <h1 className="text-lg font-bold text-ink">Giỏ mua hàng đang trống</h1>
            <p className="text-xs text-ink-muted">
              Hãy chọn mẫu trang phục mở bán trước khi tiến hành thanh toán.
            </p>
            <Link to={`/shop/${shopSlug}/products`}>
              <Button variant="primary" size="sm">
                Quay lại bộ sưu tập
              </Button>
            </Link>
          </CardContent>
        </Card>
      </div>
    );
  }

  const trackPath = createdOrder
    ? `/shop/${shopSlug}/track?code=${encodeURIComponent(createdOrder.publicCode)}${
        createdOrder.trackingToken
          ? `&token=${encodeURIComponent(createdOrder.trackingToken)}`
          : ''
      }`
    : '';

  const parsedBank = (() => {
    if (!createdOrder?.shopBankAccountInfo || createdOrder.shopBankAccountInfo === '{}') {
      return null;
    }
    try {
      return JSON.parse(createdOrder.shopBankAccountInfo) as {
        bankName?: string;
        accountNumber?: string;
        accountName?: string;
      };
    } catch {
      return null;
    }
  })();

  return (
    <div className="max-w-5xl mx-auto px-4 sm:px-6 py-6 sm:py-8 space-y-6">
      <Link
        to={`/shop/${shopSlug}/products`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Tiếp tục xem sản phẩm
      </Link>

      {createdOrder ? (
        <Card>
          <CardContent className="p-6 sm:p-8 space-y-6">
            <div className="flex flex-wrap items-start justify-between gap-4 border-b border-border-default pb-4">
              <div className="space-y-1">
                <div className="flex items-center gap-2">
                  <Badge
                    tone={(SALE_STATUS_META[createdOrder.status] || SALE_STATUS_META.PENDING_PAYMENT).tone}
                    withDot
                  >
                    {(SALE_STATUS_META[createdOrder.status] || SALE_STATUS_META.PENDING_PAYMENT).label}
                  </Badge>
                  <span className="font-mono text-sm font-bold text-primary">
                    {createdOrder.publicCode}
                  </span>
                </div>
                <h1 className="text-xl font-bold text-ink">
                  {createdOrder.paymentMethod === 'COD'
                    ? 'Đơn mua COD đã được ghi nhận'
                    : createdOrder.transferReportedAt
                      ? 'Cửa hàng đang kiểm tra giao dịch chuyển khoản'
                      : 'Đơn mua đang được giữ tồn kho 30 phút'}
                </h1>
              </div>

              {createdOrder.paymentMethod !== 'COD' &&
                !createdOrder.transferReportedAt &&
                createdOrder.status === 'PENDING_PAYMENT' && (
                  <div className="px-3.5 py-2 rounded-xl bg-status-warning-soft border border-status-warning-border flex items-center gap-2">
                    <Clock className="w-4 h-4 text-status-warning" />
                    <span className="font-mono text-sm font-bold text-status-warning-text tabular-nums">
                      {countdown}
                    </span>
                  </div>
                )}
            </div>

            <MoneySummaryList
              title="Chi tiết thanh toán đơn mua"
              items={[
                { id: 'sub', label: 'Tạm tính hàng mua', amount: createdOrder.subtotalAmount },
                { id: 'ship', label: 'Phí giao hàng', amount: createdOrder.shippingFee, tone: 'muted' },
                {
                  id: 'total',
                  label:
                    createdOrder.paymentMethod === 'COD'
                      ? 'Tổng thanh toán khi nhận hàng (COD)'
                      : 'Tổng thanh toán',
                  amount: createdOrder.totalAmount,
                  tone: 'primary',
                  isTotal: true,
                  isDividerBefore: true,
                },
              ]}
            />

            {createdOrder.paymentMethod === 'COD' ? (
              <div className="p-4 rounded-xl bg-status-success-soft border border-status-success-border flex items-start gap-2.5 text-xs text-status-success-text">
                <CheckCircle2 className="w-4 h-4 shrink-0 mt-0.5" />
                <span>
                  Đơn hàng thanh toán tiền mặt khi nhận (COD) đã được gửi tới cửa hàng. Cửa hàng sẽ liên hệ xác nhận và giao hàng cho bạn.
                </span>
              </div>
            ) : (
              <>
                <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-2.5 text-xs">
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-semibold text-ink">Nội dung chuyển khoản gợi ý</span>
                    <Button
                      type="button"
                      variant="ghost"
                      size="sm"
                      leftIcon={<Copy className="w-3.5 h-3.5" />}
                      onClick={() => copyText(`DIPXINH ${createdOrder.publicCode}`, 'nội dung CK')}
                    >
                      Sao chép
                    </Button>
                  </div>
                  <p className="font-mono font-semibold text-primary">
                    DIPXINH {createdOrder.publicCode}
                  </p>
                  {parsedBank ? (
                    <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span className="text-ink-muted">
                        Ngân hàng: <strong className="text-ink">{parsedBank.bankName || '—'}</strong> · STK:{' '}
                        <span className="font-mono font-semibold text-ink">
                          {parsedBank.accountNumber || '—'}
                        </span>{' '}
                        · {parsedBank.accountName || ''}
                      </span>
                      {parsedBank.accountNumber && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          leftIcon={<Copy className="w-3.5 h-3.5" />}
                          onClick={() => copyText(parsedBank.accountNumber!, 'số tài khoản')}
                        >
                          Copy STK
                        </Button>
                      )}
                    </div>
                  ) : createdOrder.shopBankAccountInfo && createdOrder.shopBankAccountInfo !== '{}' ? (
                    <p className="text-ink-muted">
                      Thông tin NH shop: {createdOrder.shopBankAccountInfo}
                    </p>
                  ) : null}
                </div>

                {createdOrder.status === 'PENDING_PAYMENT' && !createdOrder.transferReportedAt ? (
                  <div className="flex flex-col sm:flex-row gap-2.5">
                    <Input
                      value={proofRef}
                      onChange={(e) => setProofRef(e.target.value)}
                      placeholder="Nhập mã giao dịch ngân hàng (tùy chọn)..."
                    />
                    <Button
                      variant="primary"
                      size="md"
                      isLoading={isReporting}
                      disabled={countdown === '00:00'}
                      onClick={handleReportTransfer}
                      className="shrink-0"
                    >
                      {countdown === '00:00' ? 'Đã hết hạn giữ hàng' : 'Tôi Đã Chuyển Khoản'}
                    </Button>
                  </div>
                ) : (
                  <div className="p-3.5 rounded-xl bg-status-success-soft border border-status-success-border flex items-center gap-2 text-xs text-status-success-text">
                    <CheckCircle2 className="w-4 h-4 shrink-0" />
                    <span>Đã ghi nhận thông tin chuyển khoản. Cửa hàng sẽ đối soát và xác nhận đơn sớm nhất.</span>
                  </div>
                )}
              </>
            )}

            <div className="p-4 rounded-xl bg-surface-subtle border border-border-default flex flex-wrap items-center justify-between gap-3">
              <div className="space-y-0.5">
                <p className="text-xs font-semibold text-ink">Link tra cứu đơn hàng của bạn</p>
                <p className="text-[11px] text-ink-muted">
                  Lưu đường dẫn hoặc dùng Mã đơn <strong className="font-mono">{createdOrder.publicCode}</strong> + SĐT để tra cứu.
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
                  <Button variant="primary" size="sm" leftIcon={<ExternalLink className="w-3.5 h-3.5" />}>
                    Theo dõi đơn hàng
                  </Button>
                </Link>
              </div>
            </div>

            {!isAuthenticated && (
              <div className="p-4 rounded-xl bg-primary-soft/60 border border-primary/20 flex flex-wrap items-center justify-between gap-3">
                <div className="space-y-0.5">
                  <p className="text-xs font-semibold text-ink flex items-center gap-1.5">
                    <UserPlus className="w-4 h-4 text-primary" />
                    Tạo tài khoản để quản lý đơn dễ dàng hơn
                  </p>
                  <p className="text-[11px] text-ink-muted">
                    Đăng ký với đúng SĐT hoặc Email vừa đặt để tự động liên kết lịch sử đơn.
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
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <form onSubmit={handleCheckout} className="lg:col-span-7 space-y-5">
            <Card>
              <CardContent className="p-5 sm:p-6 space-y-4">
                <div className="space-y-1">
                  <h1 className="text-xl font-bold text-ink">Thanh toán đặt mua trang phục</h1>
                  <p className="text-xs text-ink-muted">
                    Không cần đăng nhập — hỗ trợ chuyển khoản giữ hàng 30 phút hoặc thanh toán khi nhận hàng (COD).
                  </p>
                </div>

                {!isAuthenticated && (
                  <div className="p-3 rounded-xl bg-surface-subtle border border-border-default flex flex-wrap items-center justify-between gap-2 text-xs">
                    <span className="text-ink-muted">
                      Đã có tài khoản? Đăng nhập để tự điền thông tin & lưu vào mục Đơn của tôi.
                    </span>
                    <Link
                      to={`/login?redirect=${encodeURIComponent(`/shop/${shopSlug}/checkout/buy`)}`}
                      className="font-semibold text-primary hover:underline shrink-0"
                    >
                      Đăng nhập
                    </Link>
                  </div>
                )}

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
                  <FormField label="Họ tên người nhận" required>
                    <Input
                      required
                      autoComplete="name"
                      value={customerName}
                      onChange={(e) => setCustomerName(e.target.value)}
                      placeholder="Nguyễn Thu Trang"
                    />
                  </FormField>

                  <FormField label="Số điện thoại" required>
                    <Input
                      required
                      type="tel"
                      inputMode="tel"
                      autoComplete="tel"
                      value={customerPhone}
                      onChange={(e) => setCustomerPhone(e.target.value)}
                      placeholder="0909 123 456"
                    />
                  </FormField>
                </div>

                <FormField label="Email nhận thông báo đơn hàng (tùy chọn)">
                  <Input
                    type="email"
                    inputMode="email"
                    autoComplete="email"
                    value={customerEmail}
                    onChange={(e) => setCustomerEmail(e.target.value)}
                    placeholder="khachhang@example.com"
                  />
                </FormField>

                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">Phương thức thanh toán</span>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <button
                      type="button"
                      disabled={!isBankConfigured}
                      onClick={() => setPaymentMethod('BANK_TRANSFER')}
                      className={`p-3 rounded-xl border text-left transition-colors cursor-pointer disabled:opacity-50 disabled:cursor-not-allowed ${
                        paymentMethod === 'BANK_TRANSFER'
                          ? 'border-primary bg-primary-soft/50'
                          : 'border-border-default bg-surface hover:bg-surface-subtle'
                      }`}
                    >
                      <span className="text-xs font-semibold text-ink block">
                        Chuyển khoản ngân hàng
                      </span>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        {isBankConfigured
                          ? 'Giữ hàng 30 phút để chuyển khoản'
                          : 'Shop chưa cấu hình STK nhận tiền'}
                      </span>
                    </button>
                    <button
                      type="button"
                      onClick={() => setPaymentMethod('COD')}
                      className={`p-3 rounded-xl border text-left transition-colors cursor-pointer ${
                        paymentMethod === 'COD'
                          ? 'border-primary bg-primary-soft/50'
                          : 'border-border-default bg-surface hover:bg-surface-subtle'
                      }`}
                    >
                      <span className="text-xs font-semibold text-ink block">
                        Thanh toán khi nhận hàng (COD)
                      </span>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        Trả tiền mặt khi nhận đồ
                      </span>
                    </button>
                  </div>
                  {!isBankConfigured && (
                    <p className="text-[11px] text-status-warning-text flex items-center gap-1">
                      <AlertTriangle className="w-3.5 h-3.5 shrink-0" />
                      Cửa hàng chưa cấu hình tài khoản ngân hàng, chỉ hỗ trợ thanh toán COD.
                    </p>
                  )}
                </div>

                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">Hình thức nhận hàng</span>
                  <SegmentedControl
                    fullWidth
                    ariaLabel="Hình thức nhận hàng"
                    value={pickupMethod}
                    onChange={(v) => setPickupMethod(v as 'IN_STORE' | 'LOCAL_DELIVERY')}
                    options={[
                      { value: 'IN_STORE', label: 'Nhận tại cửa hàng' },
                      { value: 'LOCAL_DELIVERY', label: 'Giao hàng tận nơi' },
                    ]}
                  />
                </div>

                {pickupMethod === 'LOCAL_DELIVERY' && (
                  <FormField label="Địa chỉ giao hàng" required>
                    <Input
                      required
                      autoComplete="street-address"
                      value={deliveryAddress}
                      onChange={(e) => setDeliveryAddress(e.target.value)}
                      placeholder="Số nhà, đường, phường/xã, quận/huyện, thành phố..."
                    />
                  </FormField>
                )}

                <FormField label="Ghi chú cho cửa hàng">
                  <Textarea
                    rows={2}
                    value={customerNote}
                    onChange={(e) => setCustomerNote(e.target.value)}
                    placeholder="Ghi chú về gói quà, khung giờ nhận..."
                  />
                </FormField>

                <Button
                  type="submit"
                  variant="primary"
                  size="lg"
                  className="w-full"
                  isLoading={isSubmitting}
                  leftIcon={<ShieldCheck className="w-4 h-4" />}
                >
                  {paymentMethod === 'COD'
                    ? `Đặt Mua COD (${formatVnd(totalAmountPreview)})`
                    : `Đặt Mua & Giữ Hàng 30 Phút (${formatVnd(totalAmountPreview)})`}
                </Button>
              </CardContent>
            </Card>
          </form>

          <Card className="lg:col-span-5">
            <CardContent className="p-5 sm:p-6 space-y-4">
              <h2 className="text-sm font-semibold text-ink">
                Sản phẩm trong giỏ ({cartItems.reduce((s, i) => s + i.quantity, 0)})
              </h2>
              <ul className="divide-y divide-border-subtle text-xs">
                {cartItems.map((item) => (
                  <li key={item.variantId} className="py-2.5 flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <p className="font-medium text-ink truncate">{item.productTitle}</p>
                      <p className="text-[11px] text-ink-muted">
                        Size {item.sizeLabel || 'Free'} × {item.quantity}
                      </p>
                    </div>
                    <span className="font-mono font-semibold text-ink tabular-nums shrink-0">
                      {formatVnd(item.unitSalePrice * item.quantity)}
                    </span>
                  </li>
                ))}
              </ul>

              <MoneySummaryList
                items={[
                  { id: 'subtotal', label: 'Tạm tính sản phẩm', amount: subtotal },
                  ...(pickupMethod === 'LOCAL_DELIVERY'
                    ? [
                        {
                          id: 'shipping',
                          label:
                            shippingFeePreview === 0 && (shop.shippingFee ?? 0) > 0
                              ? 'Phí giao hàng (Miễn phí)'
                              : 'Phí giao hàng',
                          amount: shippingFeePreview,
                          tone: 'muted' as const,
                        },
                      ]
                    : []),
                  {
                    id: 'total',
                    label: 'Tổng thanh toán dự kiến',
                    amount: totalAmountPreview,
                    tone: 'primary',
                    isTotal: true,
                    isDividerBefore: true,
                  },
                ]}
              />
              {shop.freeShippingThreshold != null && (
                <p className="text-[11px] text-ink-muted">
                  Miễn phí giao hàng cho đơn từ {formatVnd(shop.freeShippingThreshold)}.
                </p>
              )}
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
};
