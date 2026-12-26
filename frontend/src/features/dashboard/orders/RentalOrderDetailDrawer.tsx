import React, { useEffect, useMemo, useState } from 'react';
import {
  CheckCircle2,
  Clock,
  PackageCheck,
  Sparkles,
  Truck,
  Undo2,
  XCircle,
} from 'lucide-react';
import type { DomainRole } from '@/domains/auth';
import {
  catalogApi,
  inventoryApi,
  type ProductVariantDto,
  type RentalUnitDto,
} from '@/domains/catalog';
import {
  bookingApi,
  calculateOneStepSettlement,
  generateIdempotencyKey,
  HOLD_STAGE_META,
  RENTAL_STATUS_META,
  type AccessoryCheckItem,
  type RentalOrderDto,
} from '@/domains/rental';
import { AuditConfirmDialog, MoneySummaryList, type MoneySummaryItem } from '@/shared/patterns';
import {
  Badge,
  Button,
  Checkbox,
  Drawer,
  FormField,
  Input,
  MoneyInput,
  Select,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

export interface RentalOrderDetailDrawerProps {
  order: RentalOrderDto | null;
  shopId: string;
  currentRole?: DomainRole;
  isOpen: boolean;
  onClose: () => void;
  onOrderUpdated: (updated: RentalOrderDto) => void;
}

export const RentalOrderDetailDrawer: React.FC<RentalOrderDetailDrawerProps> = ({
  order,
  shopId,
  currentRole,
  isOpen,
  onClose,
  onOrderUpdated,
}) => {
  const { toast } = useToast();
  const [isSubmitting, setIsSubmitting] = useState(false);
  const canManageOverride =
    currentRole === 'SHOP_OWNER' ||
    currentRole === 'SHOP_MANAGER' ||
    currentRole === 'PLATFORM_ADMIN';

  // Confirm Advance state
  const [advanceMethod, setAdvanceMethod] = useState<'BANK_TRANSFER' | 'CASH'>('BANK_TRANSFER');
  const [externalRef, setExternalRef] = useState('');

  // Handover state
  const [handoverMethod, setHandoverMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [depositInput, setDepositInput] = useState<number>(0);
  const [checklist, setChecklist] = useState<AccessoryCheckItem[]>([]);
  const [readyUnitsByVariant, setReadyUnitsByVariant] = useState<Record<string, RentalUnitDto[]>>({});
  const [selectedUnitsByItem, setSelectedUnitsByItem] = useState<Record<string, string[]>>({});

  // Return & Settle state
  const [lateFee, setLateFee] = useState<number>(0);
  const [damageFee, setDamageFee] = useState<number>(0);
  const [settlementNote, setSettlementNote] = useState('');
  const [refundMethod, setRefundMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [extraChargeMethod, setExtraChargeMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [returnOutcomesByUnit, setReturnOutcomesByUnit] = useState<Record<string, string>>({});
  const [returnNotesByUnit, setReturnNotesByUnit] = useState<Record<string, string>>({});
  const [extraChargePaidNow, setExtraChargePaidNow] = useState<number | null>(null);

  // Debt collection state (SETTLEMENT_PENDING)
  const [debtAmount, setDebtAmount] = useState<number>(0);
  const [debtMethod, setDebtMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [debtNote, setDebtNote] = useState('');

  // Variant swap state (CONFIRMED)
  const [swapItemId, setSwapItemId] = useState<string | null>(null);
  const [swapCandidates, setSwapCandidates] = useState<ProductVariantDto[]>([]);
  const [swapTargetVariantId, setSwapTargetVariantId] = useState('');
  const [swapReason, setSwapReason] = useState('');

  // Cancel & Reject Transfer dialogs
  const [isCancelOpen, setIsCancelOpen] = useState(false);
  const [isRejectOpen, setIsRejectOpen] = useState(false);
  const [isNoShowOpen, setIsNoShowOpen] = useState(false);
  const [cancelRefundAdvance, setCancelRefundAdvance] = useState(true);
  const [cancelRefundMethod, setCancelRefundMethod] = useState<'CASH' | 'BANK_TRANSFER'>('BANK_TRANSFER');
  const [actionIdempotencyKey, setActionIdempotencyKey] = useState(() =>
    generateIdempotencyKey('ord')
  );

  useEffect(() => {
    if (!order) return;
    setActionIdempotencyKey(generateIdempotencyKey('ord'));
    setExternalRef(order.transferProofRef || '');
    setAdvanceMethod(order.channel === 'IN_STORE_POS' ? 'CASH' : 'BANK_TRANSFER');
    setDepositInput(order.depositRequired || 0);
    setChecklist(
      (order.accessoriesChecklist || []).map((item) => ({
        ...item,
        handedOver: order.status === 'CONFIRMED' ? true : Boolean(item.handedOver),
        returnedOk: order.status === 'IN_PROGRESS' ? true : Boolean(item.returnedOk),
      }))
    );
    setLateFee(order.suggestedLateFee || 0);
    setDamageFee(0);
    setSettlementNote('');
    setExtraChargeMethod('CASH');
    setReturnNotesByUnit({});
    setCancelRefundAdvance(true);
    setCancelRefundMethod('BANK_TRANSFER');

    const initOutcomes: Record<string, string> = {};
    for (const item of order.items) {
      for (const u of item.assignedUnits || []) {
        initOutcomes[u.unitId] = 'CLEANING';
      }
    }
    setReturnOutcomesByUnit(initOutcomes);
    setExtraChargePaidNow(null);
    setDebtAmount(order.extraChargeDue || 0);
    setDebtNote('');
    setSwapItemId(null);
    setSwapCandidates([]);
    setSwapTargetVariantId('');
    setSwapReason('');

    if (order.status === 'CONFIRMED' && shopId) {
      inventoryApi
        .listRentalUnits(shopId, { condition: 'READY' })
        .then((units) => {
          const grouped: Record<string, RentalUnitDto[]> = {};
          for (const u of units) {
            if (!grouped[u.variantId]) grouped[u.variantId] = [];
            grouped[u.variantId].push(u);
          }
          setReadyUnitsByVariant(grouped);

          const used = new Set<string>();
          const preselected: Record<string, string[]> = {};
          for (const item of order.items) {
            const avail = (grouped[item.variantId] || []).filter((u) => !used.has(u.id));
            const picked = avail.slice(0, item.quantity).map((u) => {
              used.add(u.id);
              return u.id;
            });
            preselected[item.id] = picked;
          }
          setSelectedUnitsByItem(preselected);
        })
        .catch(() => {});
    } else {
      setReadyUnitsByVariant({});
      setSelectedUnitsByItem({});
    }
  }, [order, shopId]);

  const settlementPreview = useMemo(
    () =>
      calculateOneStepSettlement({
        depositCollected: order?.depositCollected || 0,
        lateFee,
        damageFee,
      }),
    [damageFee, lateFee, order?.depositCollected]
  );

  if (!order) {
    return null;
  }

  const statusMeta = RENTAL_STATUS_META[order.status] || RENTAL_STATUS_META.PENDING_PAYMENT;
  const holdMeta = HOLD_STAGE_META[order.holdStage] || HOLD_STAGE_META.AWAITING_TRANSFER;
  const remainingRental = Math.max(0, order.rentalAmount + order.deliveryFee - order.advancePaid);

  const handleConfirmAdvance = async () => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.confirmAdvance(
        shopId,
        order.id,
        {
          paymentMethod: advanceMethod,
          externalReference: externalRef.trim() || undefined,
        },
        actionIdempotencyKey
      );
      toast.success(`Đã xác nhận cọc 30% cho đơn ${updated.publicCode}`);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể xác nhận cọc', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleHandover = async () => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.handoverOrder(
        shopId,
        order.id,
        {
          paymentMethod: handoverMethod,
          depositCollected: depositInput,
          accessoriesChecklist: checklist,
          unitAssignments: order.items.map((item) => ({
            orderItemId: item.id,
            variantId: item.variantId,
            rentalUnitIds: selectedUnitsByItem[item.id] || [],
          })),
        },
        actionIdempotencyKey
      );
      toast.success(`Đã giao đồ đơn ${updated.publicCode}`);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể xác nhận giao đồ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReturnAndSettle = async () => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.returnAndSettleOrder(
        shopId,
        order.id,
        {
          lateFee,
          damageFee,
          extraChargePaidNow:
            settlementPreview.customerMustPayExtra > 0 && extraChargePaidNow !== null
              ? Math.min(extraChargePaidNow, settlementPreview.customerMustPayExtra)
              : undefined,
          settlementNote: settlementNote.trim() || undefined,
          refundMethod,
          extraChargeMethod:
            settlementPreview.customerMustPayExtra > 0 ? extraChargeMethod : undefined,
          accessoriesChecklist: checklist,
          unitOutcomes: Object.entries(returnOutcomesByUnit).map(([rentalUnitId, returnCondition]) => ({
            rentalUnitId,
            returnCondition,
            notes: returnNotesByUnit[rentalUnitId]?.trim() || undefined,
          })),
        },
        actionIdempotencyKey
      );
      toast.success(
        updated.status === 'SETTLEMENT_PENDING'
          ? `Đã nhận trả đồ đơn ${updated.publicCode} (còn công nợ ${formatVnd(updated.extraChargeDue || 0)})`
          : `Đã hoàn tất & tất toán cọc đơn ${updated.publicCode}`
      );
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể tất toán đơn thuê', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleCollectDebt = async () => {
    if (!debtAmount || debtAmount <= 0) {
      toast.error('Vui lòng nhập số tiền thu công nợ lớn hơn 0');
      return;
    }
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.collectDebt(
        shopId,
        order.id,
        {
          amount: debtAmount,
          paymentMethod: debtMethod,
          note: debtNote.trim() || undefined,
        },
        generateIdempotencyKey('debt')
      );
      toast.success(
        updated.status === 'COMPLETED'
          ? `Đã thu đủ công nợ & hoàn tất đơn ${updated.publicCode}`
          : `Đã thu ${formatVnd(debtAmount)} cho đơn ${updated.publicCode}`
      );
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể thu công nợ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleOpenSwap = async (itemId: string, productId?: string | null, currentVariantId?: string) => {
    if (swapItemId === itemId) {
      setSwapItemId(null);
      return;
    }
    if (!productId) {
      toast.error('Không tìm thấy thông tin sản phẩm để đổi biến thể');
      return;
    }
    setSwapItemId(itemId);
    setSwapTargetVariantId('');
    setSwapReason('');
    try {
      const prod = await catalogApi.getProduct(shopId, productId);
      const others = (prod.variants || []).filter((v) => v.id !== currentVariantId);
      setSwapCandidates(others);
      if (others.length > 0) setSwapTargetVariantId(others[0].id);
    } catch (err) {
      toast.error('Không tải được danh sách size/màu', {
        description: err instanceof Error ? err.message : undefined,
      });
      setSwapItemId(null);
    }
  };

  const handleConfirmSwap = async () => {
    if (!swapItemId || !swapTargetVariantId) return;
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.swapVariant(shopId, order.id, {
        orderItemId: swapItemId,
        newVariantId: swapTargetVariantId,
        reason: swapReason.trim() || undefined,
      });
      setSwapItemId(null);
      toast.success(`Đã đổi size/màu cho đơn ${updated.publicCode}`);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể đổi size/màu', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleMarkNoShow = async (reason?: string) => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.markNoShow(shopId, order.id, reason?.trim() || undefined);
      setIsNoShowOpen(false);
      toast.success(`Đã đánh dấu No-Show & giải phóng lịch đơn ${updated.publicCode}`);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể đánh dấu No-Show', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleReleaseBufferEarly = async () => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.releaseBufferEarly(shopId, order.id);
      toast.success('Đã mở khóa tồn kho sớm (hoàn tất giặt ủi)');
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể mở kho sớm', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleCancelOrder = async (payload: { reason: string }) => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.cancelOrder(shopId, order.id, {
        reason: payload.reason,
        ...(canManageOverride && order.advancePaid > 0
          ? { refundAdvance: cancelRefundAdvance, refundMethod: cancelRefundMethod }
          : {}),
      });
      toast.success(`Đã hủy đơn ${updated.publicCode}`);
      setIsCancelOpen(false);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể hủy đơn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleRejectTransfer = async (payload: { reason: string }) => {
    setIsSubmitting(true);
    try {
      const updated = await bookingApi.rejectTransfer(shopId, order.id, payload.reason);
      toast.success(`Đã từ chối chứng từ & hủy đơn ${updated.publicCode}`);
      setIsRejectOpen(false);
      onOrderUpdated(updated);
    } catch (err) {
      toast.error('Không thể từ chối chứng từ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const canReleaseEarly =
    order.status === 'COMPLETED' &&
    !order.bufferReleasedAt &&
    order.blockEndAt &&
    new Date(order.blockEndAt).getTime() > Date.now();

  const summaryItems: MoneySummaryItem[] = [
    { id: 'rental', label: 'Tiền thuê trang phục', amount: order.rentalAmount },
    ...(order.deliveryFee > 0
      ? [{ id: 'ship', label: 'Phí giao nhận', amount: order.deliveryFee }]
      : []),
    {
      id: 'advance',
      label: 'Đặt trước 30% giữ chỗ',
      amount: order.advanceRequired,
      tone: order.advancePaid > 0 ? 'success' : 'muted',
    },
    {
      id: 'deposit',
      label: 'Cọc thế chân',
      amount: order.depositCollected || order.depositRequired,
      tone: 'default',
      isTotal: true,
      isDividerBefore: true,
    },
  ];

  const settlementItems: MoneySummaryItem[] = [
    { id: 'dep-collected', label: 'Cọc thế chân đã thu', amount: order.depositCollected },
    {
      id: 'late-fee',
      label: 'Phí trả trễ',
      amount: lateFee,
      prefix: lateFee > 0 ? '-' : '',
      tone: lateFee > 0 ? 'danger' : 'muted',
    },
    {
      id: 'damage-fee',
      label: 'Phí đền bù hư hỏng / thiếu phụ kiện',
      amount: damageFee,
      prefix: damageFee > 0 ? '-' : '',
      tone: damageFee > 0 ? 'danger' : 'muted',
    },
    settlementPreview.customerMustPayExtra > 0
      ? {
          id: 'extra-due',
          label: 'Khách cần đóng bù thêm',
          amount: settlementPreview.customerMustPayExtra,
          tone: 'danger',
          isTotal: true,
          isDividerBefore: true,
        }
      : {
          id: 'refund-due',
          label: 'Tiền hoàn lại khách',
          amount: settlementPreview.depositRefunded,
          tone: 'success',
          isTotal: true,
          isDividerBefore: true,
        },
  ];

  return (
    <>
      <Drawer
        isOpen={isOpen}
        onClose={onClose}
        size="lg"
        mobileSheet
        title={`Đơn thuê ${order.publicCode}`}
        description={statusMeta.shortHint}
        footer={
          <div className="flex flex-wrap items-center justify-between gap-2 w-full">
            <div className="flex items-center gap-2">
              {(order.status === 'PENDING_PAYMENT' ||
                (order.status === 'CONFIRMED' && canManageOverride)) && (
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<XCircle className="w-3.5 h-3.5 text-status-danger" />}
                  onClick={() => setIsCancelOpen(true)}
                  disabled={isSubmitting}
                >
                  Hủy đơn
                </Button>
              )}
              {order.status === 'PENDING_PAYMENT' && (
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<XCircle className="w-3.5 h-3.5 text-status-warning" />}
                  onClick={() => setIsRejectOpen(true)}
                  disabled={isSubmitting}
                >
                  Từ chối chứng từ
                </Button>
              )}
              {canReleaseEarly && (
                <Button
                  variant="outline"
                  size="sm"
                  leftIcon={<Sparkles className="w-3.5 h-3.5 text-primary" />}
                  onClick={handleReleaseBufferEarly}
                  isLoading={isSubmitting}
                >
                  Đã giặt xong — Mở kho sớm
                </Button>
              )}
            </div>

            <div className="flex items-center gap-2 ml-auto">
              <Button variant="ghost" size="sm" onClick={onClose}>
                Đóng
              </Button>
              {order.status === 'PENDING_PAYMENT' && (
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<CheckCircle2 className="w-4 h-4" />}
                  onClick={handleConfirmAdvance}
                  isLoading={isSubmitting}
                >
                  Xác nhận đã nhận cọc 30%
                </Button>
              )}
              {order.status === 'CONFIRMED' && (
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<PackageCheck className="w-4 h-4" />}
                  onClick={handleHandover}
                  isLoading={isSubmitting}
                >
                  Xác nhận thu tiền & Giao đồ
                </Button>
              )}
              {order.status === 'IN_PROGRESS' && (
                <Button
                  variant="primary"
                  size="sm"
                  leftIcon={<Undo2 className="w-4 h-4" />}
                  onClick={handleReturnAndSettle}
                  isLoading={isSubmitting}
                >
                  {settlementPreview.customerMustPayExtra > 0
                    ? 'Xác nhận thu bù & Đóng đơn'
                    : 'Xác nhận hoàn cọc & Đóng đơn'}
                </Button>
              )}
            </div>
          </div>
        }
      >
        <div className="space-y-5">
          {/* Status & Channel Header */}
          <div className="flex flex-wrap items-center gap-2">
            <Badge tone={statusMeta.tone} withDot>
              {statusMeta.label}
            </Badge>
            {order.status === 'PENDING_PAYMENT' && (
              <Badge tone={holdMeta.tone}>{holdMeta.label}</Badge>
            )}
            <Badge tone="neutral">
              {order.channel === 'IN_STORE_POS' ? 'Tại quầy POS' : 'Storefront Online'}
            </Badge>
          </div>

          {/* Customer & Rental Schedule */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 p-4 rounded-xl border border-border-default bg-surface-subtle/50 text-xs">
            <div className="space-y-1">
              <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                Khách hàng
              </span>
              <p className="text-sm font-semibold text-ink">
                {order.customer?.contactName || 'Khách lẻ'}
              </p>
              {order.customer?.contactPhone && (
                <p className="font-mono text-ink-muted">{order.customer.contactPhone}</p>
              )}
              {order.customer?.contactEmail && (
                <p className="text-ink-muted truncate">{order.customer.contactEmail}</p>
              )}
            </div>

            <div className="space-y-1">
              <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                Thời gian thuê
              </span>
              <p className="text-ink">
                Nhận: <strong className="font-mono">{formatDateTimeVi(order.pickupAt)}</strong>
              </p>
              <p className="text-ink">
                Trả: <strong className="font-mono">{formatDateTimeVi(order.returnDueAt)}</strong>
              </p>
              {order.deliveryMethod === 'LOCAL_DELIVERY' && (
                <p className="text-primary flex items-center gap-1 pt-0.5">
                  <Truck className="w-3.5 h-3.5" />
                  Giao tận nơi: {order.deliveryAddress || 'Chưa ghi địa chỉ'}
                </p>
              )}
            </div>
          </div>

          {order.alterationNote && (
            <div className="p-3 rounded-lg bg-status-info-soft border border-status-info-border text-xs text-status-info-text">
              <strong>Ghi chú chỉnh sửa / số đo:</strong> {order.alterationNote}
            </div>
          )}

          {/* Items Table */}
          <div className="space-y-2">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Sản phẩm thuê ({order.items.length})
            </h3>
            <div className="border border-border-default rounded-xl divide-y divide-border-subtle bg-surface">
              {order.items.map((item) => (
                <div key={item.id} className="p-3.5 space-y-2 text-xs">
                  <div className="flex items-center justify-between gap-3">
                    <div className="min-w-0">
                      <p className="font-semibold text-ink truncate">{item.productTitle}</p>
                      <p className="text-ink-muted mt-0.5">
                        Size {item.sizeLabel || 'Free'} · {item.colorLabel || 'Mặc định'} · SL:{' '}
                        <strong className="font-mono text-ink">×{item.quantity}</strong>
                      </p>
                      {order.status === 'CONFIRMED' && item.productId && (
                        <button
                          type="button"
                          onClick={() => handleOpenSwap(item.id, item.productId, item.variantId)}
                          className="mt-1 text-[11px] font-medium text-primary hover:underline"
                        >
                          {swapItemId === item.id ? 'Đóng đổi size / màu' : 'Đổi size / màu (cùng giá)'}
                        </button>
                      )}
                    </div>
                    <div className="text-right shrink-0 font-mono tabular-nums">
                      <p className="font-semibold text-ink">{formatVnd(item.lineRentalTotal)}</p>
                      <p className="text-[11px] text-ink-muted">Cọc: {formatVnd(item.lineDepositTotal)}</p>
                    </div>
                  </div>
                  {swapItemId === item.id && (
                    <div className="p-2.5 rounded-lg bg-surface-subtle border border-border-subtle space-y-2">
                      {swapCandidates.length === 0 ? (
                        <p className="text-[11px] text-ink-muted">Sản phẩm này không có biến thể khác.</p>
                      ) : (
                        <>
                          <Select
                            sizeVariant="sm"
                            aria-label="Chọn biến thể mới"
                            value={swapTargetVariantId}
                            onChange={(e) => setSwapTargetVariantId(e.target.value)}
                            options={swapCandidates.map((v) => ({
                              value: v.id,
                              label: `${v.sizeLabel || 'Free'} · ${v.colorLabel || 'Mặc định'} (${formatVnd(v.rentalBasePrice || 0)})`,
                            }))}
                          />
                          <Input
                            value={swapReason}
                            onChange={(e) => setSwapReason(e.target.value)}
                            placeholder="Lý do đổi size/màu (tùy chọn)"
                          />
                          <Button
                            type="button"
                            size="sm"
                            variant="primary"
                            isLoading={isSubmitting}
                            onClick={handleConfirmSwap}
                          >
                            Xác nhận đổi
                          </Button>
                        </>
                      )}
                    </div>
                  )}
                  {item.assignedUnits && item.assignedUnits.length > 0 && (
                    <div className="flex flex-wrap items-center gap-1 mt-1.5">
                      {item.assignedUnits.map((u) => (
                        <Badge key={u.unitId} tone="info" size="sm">
                          <span className="font-mono">{u.unitCode}</span>
                        </Badge>
                      ))}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>

          <MoneySummaryList title="Tổng hợp thanh toán" items={summaryItems} />

          {/* STEP 1: PENDING_PAYMENT -> Confirm Advance */}
          {order.status === 'PENDING_PAYMENT' && (
            <div className="p-4 rounded-xl border border-status-warning-border bg-status-warning-soft/40 space-y-3">
              <div className="flex items-center justify-between gap-2">
                <h3 className="text-xs font-semibold uppercase tracking-wider text-ink flex items-center gap-1.5">
                  <Clock className="w-4 h-4 text-status-warning" />
                  Đối soát tiền giữ chỗ 30% ({formatVnd(order.advanceRequired)})
                </h3>
                {order.holdExpiresAt && order.holdStage === 'AWAITING_TRANSFER' && (
                  <span className="text-[11px] font-mono text-status-warning-text">
                    Hết hạn: {formatDateTimeVi(order.holdExpiresAt)}
                  </span>
                )}
                {order.verificationExpiresAt && order.holdStage === 'AWAITING_VERIFICATION' && (
                  <span className="text-[11px] font-mono text-status-warning-text">
                    Hạn duyệt CK: {formatDateTimeVi(order.verificationExpiresAt)}
                  </span>
                )}
              </div>
              {order.transferProofRef && (
                <p className="text-xs text-ink">
                  Khách đã báo mã giao dịch:{' '}
                  <strong className="font-mono text-primary">{order.transferProofRef}</strong>
                </p>
              )}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <FormField label="Phương thức nhận tiền">
                  <Select
                    id="adv-method"
                    value={advanceMethod}
                    onChange={(e) => setAdvanceMethod(e.target.value as 'BANK_TRANSFER' | 'CASH')}
                    options={[
                      { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                      { value: 'CASH', label: 'Tiền mặt tại quầy' },
                    ]}
                  />
                </FormField>
                <FormField label="Mã tham chiếu sao kê (nếu có)">
                  <Input
                    id="adv-ref"
                    value={externalRef}
                    onChange={(e) => setExternalRef(e.target.value)}
                    placeholder="VD: FT26345..."
                  />
                </FormField>
              </div>
            </div>
          )}

          {/* STEP 2: CONFIRMED -> Handover */}
          {order.status === 'CONFIRMED' && (
            <div className="p-4 rounded-xl border border-primary/30 bg-primary-soft/20 space-y-4">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-ink">
                Giao đồ: Thu {formatVnd(remainingRental)} tiền thuê còn lại + Cọc thế chân
              </h3>
              {canManageOverride && new Date(order.pickupAt).getTime() < Date.now() && (
                <div className="flex items-center justify-between gap-2 p-2.5 rounded-lg border border-status-warning-border bg-status-warning-soft/50">
                  <span className="text-[11px] text-status-warning-text font-medium">
                    Đơn đã quá giờ nhận đồ dự kiến ({formatDateTimeVi(order.pickupAt)}).
                  </span>
                  <Button
                    type="button"
                    variant="outline"
                    size="sm"
                    onClick={() => setIsNoShowOpen(true)}
                  >
                    Đánh dấu No-Show
                  </Button>
                </div>
              )}
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <FormField label="Tiền cọc thế chân thực thu">
                  <MoneyInput
                    id="ho-deposit"
                    value={depositInput}
                    onChange={setDepositInput}
                  />
                </FormField>
                <FormField label="Phương thức thanh toán">
                  <Select
                    id="ho-method"
                    value={handoverMethod}
                    onChange={(e) => setHandoverMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')}
                    options={[
                      { value: 'CASH', label: 'Tiền mặt tại quầy' },
                      { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                    ]}
                  />
                </FormField>
              </div>

              {order.items.some((item) => (readyUnitsByVariant[item.variantId] || []).length > 0) && (
                <div className="space-y-2.5 pt-2 border-t border-border-subtle">
                  <span className="text-xs font-medium text-ink block">
                    Chọn đúng chiếc giao cho khách:
                  </span>
                  {order.items.map((item) => {
                    const candidates = readyUnitsByVariant[item.variantId] || [];
                    const picked = selectedUnitsByItem[item.id] || [];
                    return (
                      <div key={item.id} className="space-y-1.5">
                        <p className="text-[11px] text-ink-muted">
                          {item.productTitle} (Size {item.sizeLabel || 'Free'}) — Cần chọn{' '}
                          <strong className="font-mono text-ink">{item.quantity}</strong> chiếc (đã chọn{' '}
                          <strong className="font-mono text-primary">{picked.length}</strong>):
                        </p>
                        <div className="flex flex-wrap gap-1.5">
                          {candidates.map((u) => {
                            const isSelected = picked.includes(u.id);
                            return (
                              <button
                                key={u.id}
                                type="button"
                                onClick={() => {
                                  setSelectedUnitsByItem((prev) => {
                                    const cur = prev[item.id] || [];
                                    if (cur.includes(u.id)) {
                                      return { ...prev, [item.id]: cur.filter((id) => id !== u.id) };
                                    }
                                    if (cur.length >= item.quantity) {
                                      return {
                                        ...prev,
                                        [item.id]: [...cur.slice(1), u.id],
                                      };
                                    }
                                    return { ...prev, [item.id]: [...cur, u.id] };
                                  });
                                }}
                                className={`px-2.5 py-1 rounded-full text-xs font-mono border transition-colors cursor-pointer ${
                                  isSelected
                                    ? 'bg-primary text-primary-foreground border-primary font-semibold'
                                    : 'bg-surface-subtle text-ink border-border-default hover:bg-surface-hover'
                                }`}
                              >
                                {u.unitCode}
                              </button>
                            );
                          })}
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}

              {checklist.length > 0 && (
                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">
                    Kiểm đếm phụ kiện giao kèm:
                  </span>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    {checklist.map((item, idx) => (
                      <Checkbox
                        key={`${item.name}-${idx}`}
                        checked={item.handedOver}
                        onChange={(checked) =>
                          setChecklist((prev) =>
                            prev.map((c, i) =>
                              i === idx ? { ...c, handedOver: checked } : c
                            )
                          )
                        }
                        label={`${item.name} (×${item.qty})`}
                      />
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {/* STEP 3: IN_PROGRESS -> Return & 1-Step Settle */}
          {order.status === 'IN_PROGRESS' && (
            <div className="p-4 rounded-xl border border-border-default bg-surface space-y-4">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-ink">
                Nhận trả đồ & Tất toán tiền cọc 1 bước
              </h3>

              {order.items.some((i) => (i.assignedUnits || []).length > 0) && (
                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">
                    Tình trạng từng chiếc sau khi nhận trả:
                  </span>
                  <div className="space-y-2">
                    {order.items.flatMap((item) =>
                      (item.assignedUnits || []).map((u) => (
                        <div
                          key={u.unitId}
                          className="p-2.5 rounded-lg bg-surface-subtle border border-border-subtle space-y-2"
                        >
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <span className="font-mono text-xs font-semibold text-ink">
                              {u.unitCode}{' '}
                              <span className="font-sans font-normal text-ink-muted">
                                ({item.productTitle})
                              </span>
                            </span>
                            <div className="w-48">
                              <Select
                                sizeVariant="sm"
                                aria-label={`Tình trạng sau trả ${u.unitCode}`}
                                value={returnOutcomesByUnit[u.unitId] || 'CLEANING'}
                                onChange={(e) =>
                                  setReturnOutcomesByUnit((prev) => ({
                                    ...prev,
                                    [u.unitId]: e.target.value,
                                  }))
                                }
                                options={[
                                  { value: 'CLEANING', label: 'Đưa vào giặt ủi' },
                                  { value: 'ALTERATION', label: 'Cần sửa đồ' },
                                  { value: 'MAINTENANCE', label: 'Cần bảo trì / hỏng' },
                                  { value: 'OUT_OF_SERVICE', label: 'Ngưng sử dụng / Hỏng nặng' },
                                  { value: 'READY', label: 'Sẵn sàng ngay' },
                                ]}
                              />
                            </div>
                          </div>
                          <Input
                            value={returnNotesByUnit[u.unitId] || ''}
                            onChange={(e) =>
                              setReturnNotesByUnit((prev) => ({
                                ...prev,
                                [u.unitId]: e.target.value,
                              }))
                            }
                            placeholder={`Ghi chú tình trạng chiếc ${u.unitCode} (tuỳ chọn)...`}
                          />
                        </div>
                      ))
                    )}
                  </div>
                </div>
              )}

              {checklist.length > 0 && (
                <div className="space-y-2">
                  <span className="text-xs font-medium text-ink block">
                    Kiểm tra phụ kiện khách trả về:
                  </span>
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
                    {checklist.map((item, idx) => (
                      <div key={`${item.name}-${idx}`} className="flex items-center justify-between gap-2">
                        <Checkbox
                          checked={item.returnedOk}
                          onChange={(checked) =>
                            setChecklist((prev) =>
                              prev.map((c, i) =>
                                i === idx ? { ...c, returnedOk: checked } : c
                              )
                            )
                          }
                          label={`${item.name} (×${item.qty})`}
                        />
                        {!item.returnedOk && (
                          <Badge tone="danger" size="sm">
                            Thiếu / Hỏng
                          </Badge>
                        )}
                      </div>
                    ))}
                  </div>
                </div>
              )}

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <FormField
                  label="Phí trả trễ"
                  helperText={`Gợi ý hệ thống (theo chính sách ân hạn): ${formatVnd(order.suggestedLateFee)}`}
                >
                  <MoneyInput id="ret-late-fee" value={lateFee} onChange={setLateFee} />
                </FormField>
                <FormField label="Phí đền bù hư hỏng / mất phụ kiện">
                  <MoneyInput id="ret-damage-fee" value={damageFee} onChange={setDamageFee} />
                </FormField>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <FormField label="Phương thức hoàn cọc">
                  <Select
                    id="ret-method"
                    value={refundMethod}
                    onChange={(e) => setRefundMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')}
                    options={[
                      { value: 'CASH', label: 'Tiền mặt tại quầy' },
                      { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                    ]}
                  />
                </FormField>
                {settlementPreview.customerMustPayExtra > 0 && (
                  <>
                    <FormField
                      label="Số tiền bồi thường thu ngay"
                      helperText={`Tổng cần đóng bù: ${formatVnd(settlementPreview.customerMustPayExtra)}. Còn lại ghi công nợ: ${formatVnd(Math.max(0, settlementPreview.customerMustPayExtra - (extraChargePaidNow ?? settlementPreview.customerMustPayExtra)))}.`}
                    >
                      <MoneyInput
                        id="ret-extra-paid-now"
                        value={extraChargePaidNow ?? settlementPreview.customerMustPayExtra}
                        onChange={(v) =>
                          setExtraChargePaidNow(Math.min(Math.max(0, v), settlementPreview.customerMustPayExtra))
                        }
                      />
                    </FormField>
                    <FormField label="Phương thức khách đóng bù thêm">
                      <Select
                        id="ret-extra-method"
                        value={extraChargeMethod}
                        onChange={(e) =>
                          setExtraChargeMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')
                        }
                        options={[
                          { value: 'CASH', label: 'Tiền mặt tại quầy' },
                          { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                        ]}
                      />
                    </FormField>
                  </>
                )}
                <FormField label="Ghi chú tất toán">
                  <Textarea
                    id="ret-note"
                    rows={2}
                    value={settlementNote}
                    onChange={(e) => setSettlementNote(e.target.value)}
                    placeholder="VD: Thiếu 1 mấn đội đầu, trầy viền ren..."
                  />
                </FormField>
              </div>

              <MoneySummaryList title="Kết quả tất toán cọc" items={settlementItems} />
            </div>
          )}

          {(order.handedOverAt || order.returnedAt || order.settlementNote || order.cancelReason) && (
            <div className="p-3.5 rounded-lg border border-border-default bg-surface-subtle text-xs space-y-1">
              {order.handedOverAt && (
                <p className="text-ink-muted">
                  Đã giao đồ lúc: <strong className="text-ink">{formatDateTimeVi(order.handedOverAt)}</strong>
                </p>
              )}
              {order.returnedAt && (
                <p className="text-ink-muted">
                  Đã nhận trả lúc: <strong className="text-ink">{formatDateTimeVi(order.returnedAt)}</strong>
                </p>
              )}
              {order.settlementNote && (
                <p className="text-ink-muted">
                  Ghi chú tất toán: <strong className="text-ink">{order.settlementNote}</strong>
                </p>
              )}
              {order.cancelReason && (
                <p className="text-status-danger-text">
                  Lý do hủy: <strong>{order.cancelReason}</strong>
                </p>
              )}
            </div>
          )}

          {/* STEP 3B: SETTLEMENT_PENDING -> Collect Remaining Debt */}
          {order.status === 'SETTLEMENT_PENDING' && (
            <div className="p-4 rounded-xl border border-status-warning-border bg-status-warning-soft/40 space-y-3">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-ink">
                Thu công nợ bồi thường còn lại ({formatVnd(order.extraChargeDue || 0)})
              </h3>
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                <FormField label="Số tiền thu đợt này">
                  <MoneyInput
                    id="debt-amount"
                    value={debtAmount}
                    onChange={(v) =>
                      setDebtAmount(Math.min(Math.max(0, v), order.extraChargeDue || 0))
                    }
                  />
                </FormField>
                <FormField label="Phương thức thu">
                  <Select
                    id="debt-method"
                    value={debtMethod}
                    onChange={(e) => setDebtMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')}
                    options={[
                      { value: 'CASH', label: 'Tiền mặt tại quầy' },
                      { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                    ]}
                  />
                </FormField>
              </div>
              <FormField label="Ghi chú thu nợ">
                <Input
                  id="debt-note"
                  value={debtNote}
                  onChange={(e) => setDebtNote(e.target.value)}
                  placeholder="VD: Khách chuyển khoản tất toán đợt 2..."
                />
              </FormField>
              <Button
                type="button"
                variant="primary"
                size="md"
                className="w-full"
                isLoading={isSubmitting}
                onClick={handleCollectDebt}
              >
                Xác nhận thu công nợ ({formatVnd(debtAmount)})
              </Button>
            </div>
          )}

          {/* STEP 4: COMPLETED Receipt */}
          {order.status === 'COMPLETED' && (
            <MoneySummaryList
              title="Biên lai tất toán đã chốt"
              items={[
                { id: 'c-dep', label: 'Cọc thế chân đã thu', amount: order.depositCollected },
                { id: 'c-late', label: 'Phí trả trễ đã trừ', amount: order.lateFee, prefix: order.lateFee > 0 ? '-' : '' },
                { id: 'c-dmg', label: 'Phí hư hỏng đã trừ', amount: order.damageFee, prefix: order.damageFee > 0 ? '-' : '' },
                order.extraChargeCollected > 0
                  ? {
                      id: 'c-extra',
                      label: 'Khách đã đóng bù thêm',
                      amount: order.extraChargeCollected,
                      tone: 'danger',
                      isTotal: true,
                      isDividerBefore: true,
                    }
                  : {
                      id: 'c-ref',
                      label: 'Đã hoàn lại khách',
                      amount: order.depositRefunded,
                      tone: 'success',
                      isTotal: true,
                      isDividerBefore: true,
                    },
              ]}
            />
          )}
        </div>
      </Drawer>

      <AuditConfirmDialog
        isOpen={isCancelOpen}
        onClose={() => setIsCancelOpen(false)}
        onConfirm={handleCancelOrder}
        isLoading={isSubmitting}
        variant="danger"
        title={`Hủy đơn thuê ${order.publicCode}?`}
        description="Lịch giữ tồn kho của các mẫu trong đơn này sẽ được giải phóng ngay lập tức."
        reasonLabel="Lý do hủy đơn"
        reasonPlaceholder="VD: Khách đổi ý / Quá hẹn không đến nhận đồ..."
        confirmLabel="Xác nhận hủy đơn"
      >
        {canManageOverride && order.advancePaid > 0 && (
          <div className="space-y-3 pt-1">
            <Checkbox
              checked={cancelRefundAdvance}
              onChange={setCancelRefundAdvance}
              label={`Hoàn lại tiền cọc giữ lịch (${formatVnd(order.advancePaid)})`}
            />
            {cancelRefundAdvance && (
              <FormField label="Phương thức hoàn cọc">
                <Select
                  id="cancel-refund-method"
                  value={cancelRefundMethod}
                  onChange={(e) =>
                    setCancelRefundMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')
                  }
                  options={[
                    { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                    { value: 'CASH', label: 'Tiền mặt tại quầy' },
                  ]}
                />
              </FormField>
            )}
          </div>
        )}
      </AuditConfirmDialog>

      <AuditConfirmDialog
        isOpen={isNoShowOpen}
        onClose={() => setIsNoShowOpen(false)}
        variant="warning"
        title={`Đánh dấu không đến nhận (No-Show) đơn ${order.publicCode}`}
        description="Hệ thống sẽ hủy đơn, giải phóng lịch thuê và giữ lại tiền cọc đặt trước 30% theo quy định No-Show. Hành động sẽ được ghi audit log."
        reasonLabel="Ghi chú No-Show"
        reasonPlaceholder="VD: Đã gọi 3 lần không nghe máy, quá giờ nhận đồ..."
        confirmLabel="Xác nhận No-Show"
        isLoading={isSubmitting}
        onConfirm={({ reason }) => handleMarkNoShow(reason)}
      />

      <AuditConfirmDialog
        isOpen={isRejectOpen}
        onClose={() => setIsRejectOpen(false)}
        onConfirm={handleRejectTransfer}
        isLoading={isSubmitting}
        variant="danger"
        title={`Từ chối chứng từ chuyển khoản ${order.publicCode}?`}
        description="Đơn thuê sẽ bị hủy và giải phóng giữ chỗ ngay lập tức; email thông báo sẽ được gửi cho khách."
        reasonLabel="Lý do từ chối chứng từ"
        reasonPlaceholder="VD: Chưa nhận được tiền vào tài khoản / Sai nội dung chuyển khoản..."
        confirmLabel="Xác nhận từ chối"
      />
    </>
  );
};
