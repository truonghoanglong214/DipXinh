import React, { useEffect, useMemo, useState } from 'react';
import { Link, useNavigate, useOutletContext } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, Clock, Copy, ShieldCheck } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import {
  bookingApi,
  generateIdempotencyKey,
  type RentalOrderDto,
} from '@/domains/rental';
import type { Shop } from '@/domains/tenant';
import { MoneySummaryList, type MoneySummaryItem } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  FormField,
  Input,
  LoadingState,
  Select,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatCountdownMs, formatDateTimeVi, formatVnd } from '@/shared/utils';
import { RENT_DRAFT_STORAGE_KEY, type RentCheckoutDraft } from '../catalog/RentVsBuyPanel';

function parseBankInfo(raw?: string | null): { bankName?: string; accountNumber?: string; accountName?: string } {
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
  const navigate = useNavigate();
  const { user, isAuthenticated, isLoading: isAuthLoading } = useAuth();
  const { toast } = useToast();

  const [rawDraft] = useState<RentCheckoutDraft | null>(() => {
    try {
      const raw = window.sessionStorage.getItem(RENT_DRAFT_STORAGE_KEY);
      return raw ? (JSON.parse(raw) as RentCheckoutDraft) : null;
    } catch {
      return null;
    }
  });
  const draft = rawDraft && rawDraft.shopSlug === shop.slug ? rawDraft : null;
  const [idempotencyKey] = useState(() => generateIdempotencyKey('sf-rent'));

  const [customerName, setCustomerName] = useState(() => user?.displayName || '');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState(() => user?.email || '');
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [alterationNote, setAlterationNote] = useState('');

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
    if (!isAuthLoading && !isAuthenticated && draft) {
      navigate(`/login?redirect=${encodeURIComponent(`/shop/${shop.slug}/checkout/rent`)}`, {
        replace: true,
      });
    }
  }, [draft, isAuthLoading, isAuthenticated, navigate, shop.slug]);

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

  const draftSummaryItems = useMemo<MoneySummaryItem[]>(() => {
    if (!draft) return [];
    const rentalTotal = draft.unitRentalAmount * draft.quantity;
    const baseShip = shop.shippingFee ?? 0;
    const shippingPreview =
      pickupMethod === 'LOCAL_DELIVERY'
        ? shop.freeShippingThreshold != null && rentalTotal >= shop.freeShippingThreshold
          ? 0
          : baseShip
        : 0;
    const advance30 = Math.round((rentalTotal + shippingPreview) * 0.3);
    const depositTotal = draft.depositPerUnit * draft.quantity;
    return [
      {
        id: 'rental',
        label: `Tiền thuê (${draft.rentalDays} ngày × ${draft.quantity} bộ)`,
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
  }, [draft, pickupMethod, shop.freeShippingThreshold, shop.shippingFee]);

  if (isAuthLoading) {
    return (
      <div className="max-w-3xl mx-auto px-4 py-16">
        <LoadingState message="Đang kiểm tra phiên đăng nhập..." />
      </div>
    );
  }

  if (!draft && !createdOrder) {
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
    if (!draft) return;
    setErrorMsg(null);
    if (!customerName.trim() || !customerPhone.trim()) {
      setErrorMsg('Vui lòng nhập đầy đủ họ tên và số điện thoại.');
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
          pickupAt: draft.pickupAt,
          returnDueAt: draft.returnDueAt,
          pickupMethod,
          returnMethod: 'IN_STORE',
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          alterationNote: alterationNote.trim() || undefined,
          items: [{ variantId: draft.variantId, quantity: draft.quantity }],
        },
        idempotencyKey
      );
      setCreatedOrder(order);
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
    if (!createdOrder) return;
    setIsSubmitting(true);
    setErrorMsg(null);
    try {
      const updated = await bookingApi.reportTransfer(
        createdOrder.id,
        transferProofRef.trim() || undefined
      );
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

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link
        to={`/shop/${shop.slug}/products`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Quay lại cửa hàng {shop.name}
      </Link>

      {!createdOrder && draft ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 items-start">
          <Card className="lg:col-span-7">
            <CardContent className="p-5 sm:p-6">
              <h1 className="font-display text-2xl font-bold text-ink mb-1">
                Xác nhận đặt giữ chỗ thuê đồ
              </h1>
              <p className="text-xs text-ink-muted mb-5">
                Sau khi bấm giữ chỗ, hệ thống khóa tồn kho 15 phút để bạn chuyển khoản đặt cọc 30%.
              </p>

              <form onSubmit={handleCreateHold} className="space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                  <FormField label="Họ và tên" required>
                    <Input
                      value={customerName}
                      onChange={(e) => setCustomerName(e.target.value)}
                      autoComplete="name"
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
                </div>

                <FormField label="Email nhận thông báo">
                  <Input
                    type="email"
                    value={customerEmail}
                    onChange={(e) => setCustomerEmail(e.target.value)}
                    autoComplete="email"
                  />
                </FormField>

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
                  Giữ chỗ & Chuyển khoản cọc 30%
                </Button>
              </form>
            </CardContent>
          </Card>

          <div className="lg:col-span-5 space-y-4">
            <Card>
              <CardContent className="p-5 space-y-3 text-xs">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Trang phục đã chọn
                </span>
                <p className="text-sm font-semibold text-ink">{draft.productTitle}</p>
                <p className="text-ink-muted">
                  {draft.variantLabel} · Số lượng: <strong className="font-mono">×{draft.quantity}</strong>
                </p>
                <div className="pt-2 border-t border-border-subtle space-y-1 font-mono text-ink-muted">
                  <p>Nhận: {formatDateTimeVi(draft.pickupAt)}</p>
                  <p>Trả: {formatDateTimeVi(draft.returnDueAt)}</p>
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
                  Bạn có thể theo dõi trạng thái xác nhận đơn và lịch sử tiền cọc bất cứ lúc nào tại trang Đơn hàng của tôi.
                </p>
                <div className="pt-1">
                  <Link to="/account/orders">
                    <Button variant="primary" size="sm">
                      Xem Đơn Thuê Của Tôi
                    </Button>
                  </Link>
                </div>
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
                    onClick={handleReportTransfer}
                  >
                    Tôi Đã Chuyển Khoản
                  </Button>
                </div>
              </div>
            )}
          </CardContent>
        </Card>
      ) : null}
    </div>
  );
};
