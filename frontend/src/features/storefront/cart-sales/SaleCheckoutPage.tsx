import React, { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useOutletContext, useParams } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, Clock, Copy, ShieldCheck, ShoppingBag } from 'lucide-react';
import { useAuth } from '@/domains/auth';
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
  const navigate = useNavigate();
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { user, isAuthenticated } = useAuth();
  const { toast } = useToast();

  const shopSlug = slug || shop.slug;
  const [cartItems, setCartItems] = useState<SaleCartItem[]>(() =>
    saleCartStore.getItems(shopSlug)
  );
  const [idempotencyKey] = useState(() => `sf-sale-${Date.now()}`);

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
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [customerNote, setCustomerNote] = useState('');

  const [isSubmitting, setIsSubmitting] = useState(false);
  const [createdOrder, setCreatedOrder] = useState<SaleOrderDto | null>(null);
  const [proofRef, setProofRef] = useState('');
  const [isReporting, setIsReporting] = useState(false);
  const [countdown, setCountdown] = useState('30:00');

  useEffect(() => {
    if (user) {
      setCustomerName((prev) => prev || user.displayName);
      setCustomerEmail((prev) => prev || user.email);
    }
  }, [user]);

  useEffect(() => {
    if (!createdOrder?.holdExpiresAt || createdOrder.transferReportedAt) return;
    setCountdown(formatCountdown(createdOrder.holdExpiresAt));
    const timer = window.setInterval(() => {
      setCountdown(formatCountdown(createdOrder.holdExpiresAt));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [createdOrder?.holdExpiresAt, createdOrder?.transferReportedAt]);

  const subtotal = useMemo(
    () => cartItems.reduce((sum, i) => sum + i.unitSalePrice * i.quantity, 0),
    [cartItems]
  );

  const handleCheckout = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!isAuthenticated) {
      navigate(`/login?redirect=${encodeURIComponent(`/shop/${shopSlug}/checkout/buy`)}`);
      return;
    }
    if (!customerName.trim() || !customerPhone.trim()) {
      toast.warning('Vui lòng nhập họ tên và số điện thoại người nhận');
      return;
    }
    if (pickupMethod === 'LOCAL_DELIVERY' && !deliveryAddress.trim()) {
      toast.warning('Vui lòng nhập địa chỉ giao hàng');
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
          pickupMethod,
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          customerNote: customerNote.trim() || undefined,
          items: cartItems.map((i) => ({ variantId: i.variantId, quantity: i.quantity })),
        },
        idempotencyKey
      );
      saleCartStore.clear(shopSlug);
      setCreatedOrder(order);
      toast.success(`Đã tạo đơn mua ${order.publicCode} — giữ hàng 30 phút`);
    } catch (err) {
      toast.error('Không thể đặt mua hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReportTransfer = async () => {
    if (!createdOrder) return;
    setIsReporting(true);
    try {
      const updated = await salesApi.reportTransfer(
        createdOrder.id,
        proofRef.trim() || undefined
      );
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
                  {createdOrder.transferReportedAt
                    ? 'Cửa hàng đang kiểm tra giao dịch chuyển khoản'
                    : 'Đơn mua đang được giữ tồn kho 30 phút'}
                </h1>
              </div>

              {!createdOrder.transferReportedAt && createdOrder.status === 'PENDING_PAYMENT' && (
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
                  label: 'Tổng thanh toán',
                  amount: createdOrder.totalAmount,
                  tone: 'primary',
                  isTotal: true,
                  isDividerBefore: true,
                },
              ]}
            />

            <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-2 text-xs">
              <div className="flex items-center justify-between gap-2">
                <span className="font-semibold text-ink">Nội dung chuyển khoản gợi ý</span>
                <Button
                  type="button"
                  variant="ghost"
                  size="sm"
                  leftIcon={<Copy className="w-3.5 h-3.5" />}
                  onClick={() => {
                    navigator.clipboard?.writeText(`DIPXINH ${createdOrder.publicCode}`);
                    toast.success('Đã sao chép nội dung chuyển khoản');
                  }}
                >
                  Sao chép
                </Button>
              </div>
              <p className="font-mono font-semibold text-primary">
                DIPXINH {createdOrder.publicCode}
              </p>
              {createdOrder.shopBankAccountInfo && createdOrder.shopBankAccountInfo !== '{}' && (() => {
                try {
                  const bank = JSON.parse(createdOrder.shopBankAccountInfo) as {
                    bankName?: string;
                    accountNumber?: string;
                    accountName?: string;
                  };
                  return (
                    <p className="text-ink-muted">
                      Ngân hàng: <strong>{bank.bankName || '—'}</strong> · STK:{' '}
                      <span className="font-mono font-semibold text-ink">{bank.accountNumber || '—'}</span> ·{' '}
                      {bank.accountName || ''}
                    </p>
                  );
                } catch {
                  return <p className="text-ink-muted">Thông tin NH shop: {createdOrder.shopBankAccountInfo}</p>;
                }
              })()}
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
                <span>Đã ghi nhận thông tin chuyển khoản. Bạn có thể theo dõi trong mục Đơn của tôi.</span>
              </div>
            )}

            <div className="flex flex-wrap gap-3 pt-2">
              <Link to="/account/orders">
                <Button variant="primary" size="md">
                  Xem Đơn Mua Của Tôi
                </Button>
              </Link>
              <Link to={`/shop/${shopSlug}/products`}>
                <Button variant="outline" size="md">
                  Quay lại cửa hàng
                </Button>
              </Link>
            </div>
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
                    Tồn kho bán được giữ 30 phút sau khi tạo đơn để bạn chuyển khoản thanh toán.
                  </p>
                </div>

                {!isAuthenticated && (
                  <div className="p-3.5 rounded-xl bg-status-warning-soft border border-status-warning-border flex items-center justify-between gap-3 text-xs">
                    <span className="text-status-warning-text">
                      Vui lòng đăng nhập để đặt mua và theo dõi đơn hàng trong tài khoản của bạn.
                    </span>
                    <Button
                      type="button"
                      variant="primary"
                      size="sm"
                      onClick={() =>
                        navigate(
                          `/login?redirect=${encodeURIComponent(`/shop/${shopSlug}/checkout/buy`)}`
                        )
                      }
                    >
                      Đăng nhập
                    </Button>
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

                <FormField label="Email nhận thông báo đơn hàng">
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
                  Đặt Mua & Giữ Hàng 30 Phút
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
                  {
                    id: 'subtotal',
                    label: 'Tạm tính sản phẩm',
                    amount: subtotal,
                    tone: 'primary',
                    isTotal: true,
                    isDividerBefore: true,
                  },
                ]}
              />
              <p className="text-[11px] text-ink-muted">
                Phí giao hàng (nếu chọn giao tận nơi) sẽ được áp dụng tự động theo ngưỡng freeship của cửa hàng khi xác nhận đơn.
              </p>
            </CardContent>
          </Card>
        </div>
      )}
    </div>
  );
};
