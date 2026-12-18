import React, { useCallback, useEffect, useState } from 'react';
import { Link, useOutletContext, useParams, useSearchParams } from 'react-router-dom';
import {
  ArrowLeft,
  CheckCircle2,
  Clock,
  Copy,
  Search,
  ShieldCheck,
  XCircle,
} from 'lucide-react';
import {
  bookingApi,
  HOLD_STAGE_META,
  RENTAL_STATUS_META,
  type RentalOrderDto,
} from '@/domains/rental';
import { SALE_STATUS_META, salesApi, type SaleOrderDto } from '@/domains/sales';
import type { Shop } from '@/domains/tenant';
import { MoneySummaryList } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  ConfirmDialog,
  FormField,
  Input,
  LoadingState,
  useToast,
} from '@/shared/ui';
import { formatCountdownMs, formatDateTimeVi, formatVnd } from '@/shared/utils';

type TrackedOrder =
  | { kind: 'RENTAL'; data: RentalOrderDto }
  | { kind: 'SALE'; data: SaleOrderDto };

function parseBank(raw?: string | null): {
  bankName?: string;
  accountNumber?: string;
  accountName?: string;
} {
  if (!raw || raw === '{}') return {};
  try {
    const parsed = JSON.parse(raw);
    return typeof parsed === 'object' && parsed !== null ? parsed : {};
  } catch {
    return {};
  }
}

export const PublicOrderTrackingPage: React.FC = () => {
  const { slug } = useParams<{ slug: string }>();
  const { shop } = useOutletContext<{ shop: Shop }>();
  const [searchParams, setSearchParams] = useSearchParams();
  const { toast } = useToast();

  const shopSlug = slug || shop.slug;
  const initialCode = searchParams.get('code') || '';
  const initialToken = searchParams.get('token') || '';

  const [publicCode, setPublicCode] = useState(initialCode);
  const [customerPhone, setCustomerPhone] = useState('');
  const [trackingToken] = useState(initialToken);

  const [tracked, setTracked] = useState<TrackedOrder | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const [proofRef, setProofRef] = useState('');
  const [isReporting, setIsReporting] = useState(false);
  const [isCancelDialogOpen, setIsCancelDialogOpen] = useState(false);
  const [isCancelling, setIsCancelling] = useState(false);
  const [remainingMs, setRemainingMs] = useState(0);

  const performLookup = useCallback(
    async (codeInput: string, phoneInput: string, tokenInput: string) => {
      const cleanCode = codeInput.trim().toUpperCase();
      if (!cleanCode) {
        setErrorMsg('Vui lòng nhập mã đơn hàng (VD: DXR-... hoặc DXS-...).');
        return;
      }
      if (!tokenInput && !phoneInput.trim()) {
        setErrorMsg('Vui lòng nhập số điện thoại đã dùng khi đặt đơn.');
        return;
      }

      setIsLoading(true);
      setErrorMsg(null);
      try {
        const payload = {
          publicCode: cleanCode,
          customerPhone: phoneInput.trim() || undefined,
          trackingToken: tokenInput || undefined,
        };
        if (cleanCode.startsWith('DXS-')) {
          const sale = await salesApi.trackPublicOrder(shopSlug, payload);
          setTracked({ kind: 'SALE', data: sale });
        } else if (cleanCode.startsWith('DXR-')) {
          const rental = await bookingApi.trackPublicOrder(shopSlug, payload);
          setTracked({ kind: 'RENTAL', data: rental });
        } else {
          try {
            const rental = await bookingApi.trackPublicOrder(shopSlug, payload);
            setTracked({ kind: 'RENTAL', data: rental });
          } catch {
            const sale = await salesApi.trackPublicOrder(shopSlug, payload);
            setTracked({ kind: 'SALE', data: sale });
          }
        }
      } catch (err) {
        setTracked(null);
        setErrorMsg(
          err instanceof Error
            ? err.message
            : 'Không tìm thấy đơn hàng hoặc số điện thoại không khớp.'
        );
      } finally {
        setIsLoading(false);
      }
    },
    [shopSlug]
  );

  useEffect(() => {
    if (initialCode && initialToken) {
      void performLookup(initialCode, '', initialToken);
    }
  }, [initialCode, initialToken, performLookup]);

  useEffect(() => {
    if (!tracked) return;
    const expiresAt =
      tracked.kind === 'RENTAL'
        ? tracked.data.holdStage === 'AWAITING_TRANSFER'
          ? tracked.data.holdExpiresAt
          : null
        : tracked.data.paymentMethod !== 'COD' && !tracked.data.transferReportedAt
          ? tracked.data.holdExpiresAt
          : null;

    if (!expiresAt || tracked.data.status !== 'PENDING_PAYMENT') {
      setRemainingMs(0);
      return;
    }

    const target = new Date(expiresAt).getTime();
    const tick = () => setRemainingMs(Math.max(0, target - Date.now()));
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [tracked]);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const cleanCode = publicCode.trim().toUpperCase();
    setSearchParams(cleanCode ? { code: cleanCode } : {}, { replace: true });
    void performLookup(cleanCode, customerPhone, '');
  };

  const copyText = (text: string, label: string) => {
    navigator.clipboard?.writeText(text).then(() => {
      toast.success(`Đã sao chép ${label}`);
    });
  };

  const handleReportTransfer = async () => {
    if (!tracked || remainingMs <= 0) return;
    setIsReporting(true);
    try {
      const payload = {
        customerPhone: customerPhone.trim() || undefined,
        trackingToken: trackingToken || undefined,
        transferProofRef: proofRef.trim() || undefined,
      };
      if (tracked.kind === 'RENTAL') {
        const updated = await bookingApi.reportPublicTransfer(
          shopSlug,
          tracked.data.publicCode,
          payload
        );
        setTracked({ kind: 'RENTAL', data: updated });
      } else {
        const updated = await salesApi.reportPublicTransfer(
          shopSlug,
          tracked.data.publicCode,
          payload
        );
        setTracked({ kind: 'SALE', data: updated });
      }
      toast.success('Đã ghi nhận báo chuyển khoản');
    } catch (err) {
      toast.error('Không thể gửi báo chuyển khoản', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsReporting(false);
    }
  };

  const handleConfirmCancel = async () => {
    if (!tracked) return;
    setIsCancelling(true);
    try {
      const payload = {
        customerPhone: customerPhone.trim() || undefined,
        trackingToken: trackingToken || undefined,
        reason: 'Khách hàng tự hủy đơn trên trang tra cứu',
      };
      if (tracked.kind === 'RENTAL') {
        const updated = await bookingApi.cancelPublicOrder(
          shopSlug,
          tracked.data.publicCode,
          payload
        );
        setTracked({ kind: 'RENTAL', data: updated });
      } else {
        const updated = await salesApi.cancelPublicOrder(
          shopSlug,
          tracked.data.publicCode,
          payload
        );
        setTracked({ kind: 'SALE', data: updated });
      }
      setIsCancelDialogOpen(false);
      toast.success('Đã hủy đơn hàng');
    } catch (err) {
      toast.error('Không thể hủy đơn hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsCancelling(false);
    }
  };

  return (
    <div className="max-w-4xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link
        to={`/shop/${shopSlug}/products`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Quay lại cửa hàng {shop.name}
      </Link>

      <Card>
        <CardContent className="p-5 sm:p-6 space-y-4">
          <div className="space-y-1">
            <h1 className="font-display text-2xl font-bold text-ink">
              Tra cứu đơn hàng tại {shop.name}
            </h1>
            <p className="text-xs text-ink-muted">
              Nhập mã đơn thuê (DXR-...) hoặc đơn mua (DXS-...) cùng số điện thoại đặt hàng để xem tiến độ, chuyển khoản hoặc hủy đơn.
            </p>
          </div>

          <form onSubmit={handleSearchSubmit} className="grid grid-cols-1 sm:grid-cols-12 gap-3 items-end">
            <div className="sm:col-span-5">
              <FormField label="Mã đơn hàng" required>
                <Input
                  value={publicCode}
                  onChange={(e) => setPublicCode(e.target.value)}
                  placeholder="VD: DXR-20261218-XXXX"
                  className="font-mono uppercase"
                  required
                />
              </FormField>
            </div>
            <div className="sm:col-span-4">
              <FormField label="Số điện thoại đặt đơn" required={!trackingToken}>
                <Input
                  type="tel"
                  inputMode="tel"
                  value={customerPhone}
                  onChange={(e) => setCustomerPhone(e.target.value)}
                  placeholder="0901 234 567"
                  required={!trackingToken}
                />
              </FormField>
            </div>
            <div className="sm:col-span-3">
              <Button
                type="submit"
                variant="primary"
                size="md"
                className="w-full"
                isLoading={isLoading}
                leftIcon={<Search className="w-4 h-4" />}
              >
                Tra cứu đơn
              </Button>
            </div>
          </form>

          {errorMsg && (
            <p
              role="alert"
              className="text-xs text-status-danger-text bg-status-danger-soft border border-status-danger-border rounded-lg p-3"
            >
              {errorMsg}
            </p>
          )}
        </CardContent>
      </Card>

      {isLoading ? (
        <LoadingState message="Đang tìm thông tin đơn hàng..." />
      ) : tracked?.kind === 'RENTAL' ? (
        (() => {
          const order = tracked.data;
          const statusMeta =
            RENTAL_STATUS_META[order.status] || RENTAL_STATUS_META.PENDING_PAYMENT;
          const holdMeta = HOLD_STAGE_META[order.holdStage];
          const bank = parseBank(order.bankAccountInfo);
          const isPendingTransfer =
            order.status === 'PENDING_PAYMENT' && order.holdStage === 'AWAITING_TRANSFER';

          return (
            <Card>
              <CardContent className="p-6 space-y-5">
                <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border-subtle pb-4">
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-base font-bold text-primary">
                        {order.publicCode}
                      </span>
                      <Badge tone={statusMeta.tone} withDot>
                        {statusMeta.label}
                      </Badge>
                      {order.status === 'PENDING_PAYMENT' && holdMeta && (
                        <Badge tone={holdMeta.tone}>{holdMeta.label}</Badge>
                      )}
                    </div>
                    <p className="text-xs text-ink-muted font-mono">
                      Nhận: {formatDateTimeVi(order.pickupAt)} → Trả: {formatDateTimeVi(order.returnDueAt)}
                    </p>
                  </div>

                  {isPendingTransfer && (
                    <Badge tone="warning" size="md">
                      <Clock className="w-3.5 h-3.5 mr-1" />
                      {remainingMs > 0 ? `Còn ${formatCountdownMs(remainingMs)}` : 'Đã hết hạn giữ'}
                    </Badge>
                  )}
                </div>

                {/* Timeline */}
                <div className="grid grid-cols-2 sm:grid-cols-4 gap-2 text-[11px]">
                  {[
                    { label: '1. Giữ chỗ', at: order.createdAt, done: true },
                    {
                      label: '2. Xác nhận cọc 30%',
                      at: order.confirmedAt,
                      done: Boolean(order.confirmedAt),
                    },
                    {
                      label: '3. Giao đồ',
                      at: order.handedOverAt,
                      done: Boolean(order.handedOverAt),
                    },
                    {
                      label: '4. Trả & Tất toán',
                      at: order.settledAt || order.returnedAt,
                      done: Boolean(order.settledAt || order.returnedAt),
                    },
                  ].map((step) => (
                    <div
                      key={step.label}
                      className={`p-2.5 rounded-lg border ${
                        step.done
                          ? 'bg-emerald-50/70 border-emerald-200 text-emerald-900'
                          : 'bg-surface-subtle border-border-subtle text-ink-muted'
                      }`}
                    >
                      <p className="font-semibold">{step.label}</p>
                      <p className="font-mono mt-0.5">{step.at ? formatDateTimeVi(step.at) : '—'}</p>
                    </div>
                  ))}
                </div>

                {order.status === 'CANCELLED' && (
                  <div className="p-3 rounded-lg bg-status-danger-soft border border-status-danger-border text-xs text-status-danger-text flex items-center gap-2">
                    <XCircle className="w-4 h-4 shrink-0" />
                    <span>
                      Đơn đã hủy{order.cancelReason ? `: ${order.cancelReason}` : '.'}
                    </span>
                  </div>
                )}

                <div className="space-y-2 text-xs">
                  {order.items.map((item) => (
                    <div key={item.id} className="flex items-center justify-between gap-3">
                      <span className="text-ink font-medium">
                        {item.productTitle} (Size {item.sizeLabel || 'Free'}) × {item.quantity}
                      </span>
                      <span className="font-mono text-ink-muted">
                        {formatVnd(item.lineRentalTotal)}
                      </span>
                    </div>
                  ))}
                </div>

                <MoneySummaryList
                  items={[
                    { id: 'rental', label: 'Tổng tiền thuê', amount: order.rentalAmount },
                    { id: 'adv', label: 'Cọc giữ chỗ 30%', amount: order.advanceRequired, tone: 'primary' },
                    { id: 'dep', label: 'Cọc thế chân khi nhận đồ', amount: order.depositRequired, tone: 'muted' },
                  ]}
                />

                {isPendingTransfer && (
                  <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-3 text-xs">
                    <p className="font-semibold text-ink flex items-center gap-1.5">
                      <ShieldCheck className="w-4 h-4 text-primary" />
                      Thông tin chuyển khoản cọc 30% ({formatVnd(order.advanceRequired)})
                    </p>
                    <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        <strong>{bank.bankName || 'Ngân hàng'}</strong> · STK:{' '}
                        <strong className="font-mono">{bank.accountNumber || 'Liên hệ shop'}</strong>{' '}
                        {bank.accountName ? `(${bank.accountName})` : ''}
                      </span>
                      {bank.accountNumber && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          leftIcon={<Copy className="w-3.5 h-3.5" />}
                          onClick={() => copyText(bank.accountNumber!, 'số tài khoản')}
                        >
                          Copy STK
                        </Button>
                      )}
                    </div>
                    <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        Nội dung CK: <strong className="font-mono text-primary">{order.publicCode}</strong>
                      </span>
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        leftIcon={<Copy className="w-3.5 h-3.5" />}
                        onClick={() => copyText(order.publicCode, 'nội dung CK')}
                      >
                        Copy nội dung
                      </Button>
                    </div>
                    <div className="flex flex-col sm:flex-row gap-2">
                      <Input
                        value={proofRef}
                        onChange={(e) => setProofRef(e.target.value)}
                        placeholder="Nhập mã giao dịch chuyển khoản (tùy chọn)..."
                      />
                      <Button
                        variant="primary"
                        size="md"
                        isLoading={isReporting}
                        disabled={remainingMs <= 0}
                        onClick={handleReportTransfer}
                        className="shrink-0"
                      >
                        {remainingMs <= 0 ? 'Đã hết hạn giữ' : 'Tôi Đã Chuyển Khoản'}
                      </Button>
                    </div>
                  </div>
                )}

                {order.status === 'PENDING_PAYMENT' && (
                  <div className="flex justify-end pt-1">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setIsCancelDialogOpen(true)}
                    >
                      Hủy đơn thuê này
                    </Button>
                  </div>
                )}
              </CardContent>
            </Card>
          );
        })()
      ) : tracked?.kind === 'SALE' ? (
        (() => {
          const order = tracked.data;
          const statusMeta =
            SALE_STATUS_META[order.status] || SALE_STATUS_META.PENDING_PAYMENT;
          const bank = parseBank(order.shopBankAccountInfo);
          const isPendingBank =
            order.status === 'PENDING_PAYMENT' &&
            order.paymentMethod !== 'COD' &&
            !order.transferReportedAt;

          return (
            <Card>
              <CardContent className="p-6 space-y-5">
                <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border-subtle pb-4">
                  <div className="space-y-1">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-base font-bold text-primary">
                        {order.publicCode}
                      </span>
                      <Badge tone={statusMeta.tone} withDot>
                        {statusMeta.label}
                      </Badge>
                      <Badge tone="neutral">
                        {order.paymentMethod === 'COD' ? 'Thanh toán COD' : 'Chuyển khoản'}
                      </Badge>
                    </div>
                    <p className="text-xs text-ink-muted font-mono">
                      Đặt lúc: {formatDateTimeVi(order.createdAt)}
                    </p>
                  </div>

                  {isPendingBank && (
                    <Badge tone="warning" size="md">
                      <Clock className="w-3.5 h-3.5 mr-1" />
                      {remainingMs > 0 ? `Còn ${formatCountdownMs(remainingMs)}` : 'Đã hết hạn giữ'}
                    </Badge>
                  )}
                </div>

                <div className="grid grid-cols-3 gap-2 text-[11px]">
                  {[
                    { label: '1. Đã đặt đơn', at: order.createdAt, done: true },
                    {
                      label:
                        order.paymentMethod === 'COD' ? '2. Đã thu tiền' : '2. Đã thanh toán',
                      at: order.paidAt,
                      done: Boolean(order.paidAt),
                    },
                    {
                      label: '3. Hoàn tất giao',
                      at: order.completedAt,
                      done: Boolean(order.completedAt),
                    },
                  ].map((step) => (
                    <div
                      key={step.label}
                      className={`p-2.5 rounded-lg border ${
                        step.done
                          ? 'bg-emerald-50/70 border-emerald-200 text-emerald-900'
                          : 'bg-surface-subtle border-border-subtle text-ink-muted'
                      }`}
                    >
                      <p className="font-semibold">{step.label}</p>
                      <p className="font-mono mt-0.5">{step.at ? formatDateTimeVi(step.at) : '—'}</p>
                    </div>
                  ))}
                </div>

                {order.status === 'CANCELLED' && (
                  <div className="p-3 rounded-lg bg-status-danger-soft border border-status-danger-border text-xs text-status-danger-text flex items-center gap-2">
                    <XCircle className="w-4 h-4 shrink-0" />
                    <span>
                      Đơn đã hủy{order.cancelReason ? `: ${order.cancelReason}` : '.'}
                    </span>
                  </div>
                )}

                <div className="space-y-2 text-xs">
                  {order.items.map((item) => (
                    <div key={item.id} className="flex items-center justify-between gap-3">
                      <span className="text-ink font-medium">
                        {item.productTitle} (Size {item.sizeLabel || 'Free'}) × {item.quantity}
                      </span>
                      <span className="font-mono text-ink-muted">{formatVnd(item.lineTotal)}</span>
                    </div>
                  ))}
                </div>

                <MoneySummaryList
                  items={[
                    { id: 'sub', label: 'Tạm tính sản phẩm', amount: order.subtotalAmount },
                    { id: 'ship', label: 'Phí giao hàng', amount: order.shippingFee, tone: 'muted' },
                    {
                      id: 'total',
                      label: 'Tổng thanh toán',
                      amount: order.totalAmount,
                      tone: 'primary',
                      isTotal: true,
                      isDividerBefore: true,
                    },
                  ]}
                />

                {order.transferReportedAt && order.status === 'PENDING_PAYMENT' && (
                  <div className="p-3 rounded-lg bg-status-info-soft border border-status-info-border text-xs text-status-info-text flex items-center gap-2">
                    <CheckCircle2 className="w-4 h-4 shrink-0" />
                    <span>Đã báo chuyển khoản — Cửa hàng đang đối soát sao kê.</span>
                  </div>
                )}

                {isPendingBank && (
                  <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-3 text-xs">
                    <p className="font-semibold text-ink flex items-center gap-1.5">
                      <ShieldCheck className="w-4 h-4 text-primary" />
                      Thông tin chuyển khoản ({formatVnd(order.totalAmount)})
                    </p>
                    <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        <strong>{bank.bankName || 'Ngân hàng'}</strong> · STK:{' '}
                        <strong className="font-mono">{bank.accountNumber || 'Liên hệ shop'}</strong>{' '}
                        {bank.accountName ? `(${bank.accountName})` : ''}
                      </span>
                      {bank.accountNumber && (
                        <Button
                          type="button"
                          variant="ghost"
                          size="sm"
                          leftIcon={<Copy className="w-3.5 h-3.5" />}
                          onClick={() => copyText(bank.accountNumber!, 'số tài khoản')}
                        >
                          Copy STK
                        </Button>
                      )}
                    </div>
                    <div className="flex flex-wrap items-center justify-between gap-2 p-2.5 rounded-lg bg-surface border border-border-default">
                      <span>
                        Nội dung CK:{' '}
                        <strong className="font-mono text-primary">DIPXINH {order.publicCode}</strong>
                      </span>
                      <Button
                        type="button"
                        variant="ghost"
                        size="sm"
                        leftIcon={<Copy className="w-3.5 h-3.5" />}
                        onClick={() => copyText(`DIPXINH ${order.publicCode}`, 'nội dung CK')}
                      >
                        Copy nội dung
                      </Button>
                    </div>
                    <div className="flex flex-col sm:flex-row gap-2">
                      <Input
                        value={proofRef}
                        onChange={(e) => setProofRef(e.target.value)}
                        placeholder="Nhập mã giao dịch chuyển khoản (tùy chọn)..."
                      />
                      <Button
                        variant="primary"
                        size="md"
                        isLoading={isReporting}
                        disabled={remainingMs <= 0}
                        onClick={handleReportTransfer}
                        className="shrink-0"
                      >
                        {remainingMs <= 0 ? 'Đã hết hạn giữ' : 'Tôi Đã Chuyển Khoản'}
                      </Button>
                    </div>
                  </div>
                )}

                {order.status === 'PENDING_PAYMENT' && (
                  <div className="flex justify-end pt-1">
                    <Button
                      variant="outline"
                      size="sm"
                      onClick={() => setIsCancelDialogOpen(true)}
                    >
                      Hủy đơn mua này
                    </Button>
                  </div>
                )}
              </CardContent>
            </Card>
          );
        })()
      ) : null}

      <ConfirmDialog
        isOpen={isCancelDialogOpen}
        onClose={() => setIsCancelDialogOpen(false)}
        onConfirm={handleConfirmCancel}
        title="Xác nhận hủy đơn hàng?"
        description="Hệ thống sẽ hủy đơn đang chờ thanh toán và trả lại tồn kho cho cửa hàng. Thao tác này không thể hoàn tác."
        confirmLabel="Xác nhận hủy đơn"
        cancelLabel="Quay lại"
        variant="danger"
        isLoading={isCancelling}
      />
    </div>
  );
};
