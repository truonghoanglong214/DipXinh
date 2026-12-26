import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { CheckCircle2, PackageCheck, Plus, XCircle } from 'lucide-react';
import { SALE_STATUS_META, salesApi, type SaleOrderDto } from '@/domains/sales';
import { FilterToolbar, MoneySummaryList } from '@/shared/patterns';
import {
  Badge,
  Button,
  Checkbox,
  ConfirmDialog,
  DataTable,
  Drawer,
  FormField,
  Input,
  Select,
  Textarea,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';
import { PosSaleDrawer } from './PosSaleDrawer';

export interface SaleOrdersTabProps {
  shopId: string;
  shippingFee?: number;
  freeShippingThreshold?: number | null;
  canCancelPaid?: boolean;
  refreshKey?: number;
  isPosOpen?: boolean;
  onClosePos?: () => void;
  onOpenPos?: () => void;
}

const SALE_STATUS_CHIPS = [
  { id: 'ALL', label: 'Tất cả' },
  { id: 'PENDING_PAYMENT', label: 'Chờ thanh toán' },
  { id: 'PAID', label: 'Đã thu tiền' },
  { id: 'COMPLETED', label: 'Đã giao hàng' },
  { id: 'CANCELLED', label: 'Đã hủy' },
  { id: 'EXPIRED', label: 'Hết hạn' },
];

export const SaleOrdersTab: React.FC<SaleOrdersTabProps> = ({
  shopId,
  shippingFee = 0,
  freeShippingThreshold = null,
  canCancelPaid = true,
  refreshKey = 0,
  isPosOpen = false,
  onClosePos,
  onOpenPos,
}) => {
  const { toast } = useToast();
  const [orders, setOrders] = useState<SaleOrderDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [search, setSearch] = useState('');
  const [selectedOrder, setSelectedOrder] = useState<SaleOrderDto | null>(null);
  const [cancelReason, setCancelReason] = useState('');
  const [cancelRefundMethod, setCancelRefundMethod] = useState<'CASH' | 'BANK_TRANSFER'>('BANK_TRANSFER');
  const [isCancelConfirmOpen, setIsCancelConfirmOpen] = useState(false);
  const [isPartialRefundOpen, setIsPartialRefundOpen] = useState(false);
  const [refundQtyByItem, setRefundQtyByItem] = useState<Record<string, number>>({});
  const [restockByItem, setRestockByItem] = useState<Record<string, boolean>>({});
  const [partialRefundReason, setPartialRefundReason] = useState('');
  const [actionLoading, setActionLoading] = useState(false);

  const loadOrders = useCallback(async () => {
    setIsLoading(true);
    try {
      const list = await salesApi.listShopOrders(shopId);
      setOrders(list);
    } catch (err) {
      toast.error('Không thể tải danh sách đơn bán hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [shopId, toast]);

  useEffect(() => {
    loadOrders();
  }, [loadOrders, refreshKey]);

  const filteredOrders = useMemo(() => {
    const q = search.trim().toLowerCase();
    return orders.filter((o) => {
      if (statusFilter !== 'ALL' && o.status !== statusFilter) return false;
      if (!q) return true;
      return (
        o.publicCode.toLowerCase().includes(q) ||
        (o.customer?.name || '').toLowerCase().includes(q) ||
        (o.customer?.phone || '').toLowerCase().includes(q) ||
        o.items.some((i) => i.productTitle.toLowerCase().includes(q))
      );
    });
  }, [orders, search, statusFilter]);

  const chipsWithCount = useMemo(
    () =>
      SALE_STATUS_CHIPS.map((c) => ({
        ...c,
        count: c.id === 'ALL' ? orders.length : orders.filter((o) => o.status === c.id).length,
      })),
    [orders]
  );

  const updateOrderInState = (updated: SaleOrderDto) => {
    setOrders((prev) => prev.map((o) => (o.id === updated.id ? updated : o)));
    setSelectedOrder(updated);
  };

  const handleConfirmPayment = async () => {
    if (!selectedOrder) return;
    setActionLoading(true);
    try {
      const updated = await salesApi.confirmPayment(shopId, selectedOrder.id, {
        paymentMethod: selectedOrder.paymentMethod || 'BANK_TRANSFER',
      });
      updateOrderInState(updated);
      toast.success(`Đã xác nhận thanh toán & trừ tồn kho cho ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể xác nhận thanh toán', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setActionLoading(false);
    }
  };

  const handleConfirmCod = async () => {
    if (!selectedOrder) return;
    setActionLoading(true);
    try {
      const updated = await salesApi.confirmCod(shopId, selectedOrder.id);
      updateOrderInState(updated);
      toast.success(`Đã xác nhận đơn COD ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể xác nhận đơn COD', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setActionLoading(false);
    }
  };

  const handleComplete = async () => {
    if (!selectedOrder) return;
    setActionLoading(true);
    try {
      const updated = await salesApi.completeOrder(shopId, selectedOrder.id);
      updateOrderInState(updated);
      toast.success(`Đã đánh dấu giao hàng hoàn tất cho ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể hoàn tất đơn bán', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setActionLoading(false);
    }
  };

  const handlePartialRefund = async () => {
    if (!selectedOrder) return;
    const lines = selectedOrder.items
      .map((item) => ({
        orderItemId: item.id,
        quantity: refundQtyByItem[item.id] || 0,
        restock: restockByItem[item.id] ?? true,
      }))
      .filter((l) => l.quantity > 0);
    if (lines.length === 0) {
      toast.error('Vui lòng chọn ít nhất 1 sản phẩm có số lượng hoàn > 0');
      return;
    }
    setActionLoading(true);
    try {
      const updated = await salesApi.refundItems(shopId, selectedOrder.id, {
        items: lines,
        refundMethod: cancelRefundMethod,
        reason: partialRefundReason.trim() || undefined,
      });
      updateOrderInState(updated);
      setIsPartialRefundOpen(false);
      setRefundQtyByItem({});
      setPartialRefundReason('');
      toast.success(`Đã hoàn trả một phần đơn bán ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể hoàn trả sản phẩm', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setActionLoading(false);
    }
  };

  const handleCancel = async () => {
    if (!selectedOrder) return;
    setActionLoading(true);
    try {
      const isPaidOrDone = selectedOrder.status === 'PAID' || selectedOrder.status === 'COMPLETED';
      const updated = await salesApi.cancelOrder(
        shopId,
        selectedOrder.id,
        cancelReason.trim() || undefined,
        isPaidOrDone ? cancelRefundMethod : undefined
      );
      updateOrderInState(updated);
      setCancelReason('');
      setIsCancelConfirmOpen(false);
      toast.success(`Đã hủy đơn bán ${updated.publicCode}`);
    } catch (err) {
      toast.error('Không thể hủy đơn bán', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setActionLoading(false);
    }
  };

  const columns: DataTableColumn<SaleOrderDto>[] = [
    {
      id: 'code',
      header: 'Mã đơn mua',
      isMobilePrimary: true,
      cell: (row) => (
        <div>
          <span className="font-mono text-xs font-semibold text-primary block">
            {row.publicCode}
          </span>
          <span className="text-[11px] text-ink-muted">
            {row.channel === 'IN_STORE_POS' ? 'Quầy POS' : 'Storefront'}
          </span>
        </div>
      ),
    },
    {
      id: 'customer',
      header: 'Khách hàng',
      cell: (row) => (
        <div>
          <p className="text-xs font-medium text-ink">{row.customer?.name || 'Khách lẻ'}</p>
          <p className="text-[11px] font-mono text-ink-muted">{row.customer?.phone || '—'}</p>
        </div>
      ),
    },
    {
      id: 'items',
      header: 'Sản phẩm mua',
      cell: (row) => (
        <div className="max-w-[220px]">
          <p className="text-xs text-ink truncate">
            {row.items[0]?.productTitle || 'Trang phục'}
            {row.items.length > 1 ? ` (+${row.items.length - 1})` : ''}
          </p>
          <p className="text-[11px] text-ink-muted">
            {row.items.reduce((s, i) => s + i.quantity, 0)} sản phẩm
          </p>
        </div>
      ),
    },
    {
      id: 'total',
      header: 'Tổng tiền',
      align: 'right',
      cell: (row) => (
        <div className="font-mono tabular-nums">
          <p className="text-xs font-semibold text-ink">{formatVnd(row.totalAmount)}</p>
          <p className="text-[11px] text-ink-muted">Đã thu: {formatVnd(row.paidAmount)}</p>
        </div>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => {
        const meta = SALE_STATUS_META[row.status] || SALE_STATUS_META.PENDING_PAYMENT;
        return (
          <div className="flex flex-col items-start gap-1">
            <Badge tone={meta.tone} size="sm" withDot>
              {meta.label}
            </Badge>
            {row.status === 'PENDING_PAYMENT' && row.transferReportedAt && (
              <span className="text-[10px] font-medium text-status-info-text">
                Khách đã báo CK
              </span>
            )}
            {row.status === 'PENDING_PAYMENT' && row.paymentMethod === 'COD' && !row.codConfirmedAt && (
              <span className="text-[10px] font-medium text-status-warning-text">
                Chờ xác nhận COD
              </span>
            )}
            {row.status === 'PENDING_PAYMENT' && row.paymentMethod === 'COD' && row.codConfirmedAt && (
              <span className="text-[10px] font-medium text-status-success-text">
                Đã duyệt COD
              </span>
            )}
          </div>
        );
      },
    },
  ];

  const canCancelSelected =
    selectedOrder &&
    selectedOrder.status !== 'CANCELLED' &&
    selectedOrder.status !== 'EXPIRED' &&
    (selectedOrder.status === 'PENDING_PAYMENT' || canCancelPaid);

  return (
    <div className="space-y-4">
      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder="Tìm mã đơn mua (DXM-...), tên hoặc SĐT khách..."
        filters={chipsWithCount}
        activeFilterId={statusFilter}
        onFilterChange={setStatusFilter}
        extraControls={
          onOpenPos ? (
            <Button
              variant="primary"
              size="sm"
              leftIcon={<Plus className="w-3.5 h-3.5" />}
              onClick={onOpenPos}
            >
              Bán tại quầy POS
            </Button>
          ) : undefined
        }
      />

      <DataTable
        columns={columns}
        data={filteredOrders}
        getRowKey={(r) => r.id}
        isLoading={isLoading}
        onRowClick={(row) => setSelectedOrder(row)}
        emptyTitle="Chưa có đơn bán hàng nào"
        emptyDescription="Đơn mua online từ Storefront hoặc đơn bán tại quầy POS sẽ hiển thị tại đây."
      />

      <Drawer
        isOpen={Boolean(selectedOrder)}
        onClose={() => setSelectedOrder(null)}
        side="right"
        size="md"
        mobileSheet
        title={selectedOrder ? `Đơn bán ${selectedOrder.publicCode}` : 'Chi tiết đơn bán'}
        description={selectedOrder ? formatDateTimeVi(selectedOrder.createdAt) : undefined}
      >
        {selectedOrder && (
          <div className="space-y-5">
            <div className="flex items-center justify-between gap-2 pb-3 border-b border-border-default">
              <Badge
                tone={(SALE_STATUS_META[selectedOrder.status] || SALE_STATUS_META.PENDING_PAYMENT).tone}
                withDot
              >
                {(SALE_STATUS_META[selectedOrder.status] || SALE_STATUS_META.PENDING_PAYMENT).label}
              </Badge>
              <span className="text-xs font-mono text-ink-muted">
                {selectedOrder.channel === 'IN_STORE_POS' ? 'Quầy POS' : 'Storefront Online'}
              </span>
            </div>

            <div className="p-3.5 rounded-xl bg-surface-subtle border border-border-default text-xs space-y-1">
              <p className="font-semibold text-ink">{selectedOrder.customer?.name || 'Khách lẻ'}</p>
              <p className="font-mono text-ink-muted">{selectedOrder.customer?.phone || '—'}</p>
              {selectedOrder.deliveryAddress && (
                <p className="text-ink-muted">Giao đến: {selectedOrder.deliveryAddress}</p>
              )}
              {selectedOrder.transferProofRef && (
                <p className="font-mono text-primary">Mã GD khách báo: {selectedOrder.transferProofRef}</p>
              )}
            </div>

            <ul className="divide-y divide-border-subtle text-xs">
              {selectedOrder.items.map((item) => (
                <li key={item.id} className="py-2.5 flex items-center justify-between gap-2">
                  <div>
                    <p className="font-medium text-ink">{item.productTitle}</p>
                    <p className="text-[11px] text-ink-muted">
                      Size {item.sizeLabel || 'Free'} × {item.quantity}
                      {(item.refundedQuantity || 0) > 0 && (
                        <span className="ml-1 text-status-danger-text font-medium">
                          (Đã hoàn {item.refundedQuantity})
                        </span>
                      )}
                    </p>
                  </div>
                  <span className="font-mono font-semibold text-ink tabular-nums">
                    {formatVnd(item.lineTotal)}
                  </span>
                </li>
              ))}
            </ul>

            <MoneySummaryList
              items={[
                { id: 'sub', label: 'Tạm tính', amount: selectedOrder.subtotalAmount },
                { id: 'ship', label: 'Phí giao hàng', amount: selectedOrder.shippingFee, tone: 'muted' },
                {
                  id: 'total',
                  label: 'Tổng cộng',
                  amount: selectedOrder.totalAmount,
                  tone: 'primary',
                  isTotal: true,
                  isDividerBefore: true,
                },
              ]}
            />

            <div className="space-y-2.5 pt-2">
              {selectedOrder.status === 'PENDING_PAYMENT' &&
                selectedOrder.holdExpiresAt && (
                  <p className="text-[11px] font-mono text-status-warning-text">
                    {selectedOrder.paymentMethod === 'COD'
                      ? `Hạn xác nhận COD: ${new Date(selectedOrder.holdExpiresAt).toLocaleString('vi-VN')}`
                      : selectedOrder.transferReportedAt
                        ? `Hạn duyệt chứng từ CK: ${new Date(selectedOrder.holdExpiresAt).toLocaleString('vi-VN')}`
                        : `Hạn giữ hàng: ${new Date(selectedOrder.holdExpiresAt).toLocaleString('vi-VN')}`}
                  </p>
                )}

              {selectedOrder.status === 'PENDING_PAYMENT' &&
                selectedOrder.paymentMethod === 'COD' &&
                !selectedOrder.codConfirmedAt && (
                  <Button
                    variant="outline"
                    size="md"
                    className="w-full"
                    isLoading={actionLoading}
                    leftIcon={<CheckCircle2 className="w-4 h-4" />}
                    onClick={handleConfirmCod}
                  >
                    Xác Nhận Đơn COD &amp; Giữ Hàng Giao
                  </Button>
                )}

              {selectedOrder.status === 'PENDING_PAYMENT' && (
                <Button
                  variant="primary"
                  size="md"
                  className="w-full"
                  isLoading={actionLoading}
                  leftIcon={<CheckCircle2 className="w-4 h-4" />}
                  onClick={handleConfirmPayment}
                >
                  Xác Nhận Đã Nhận Tiền & Trừ Kho
                </Button>
              )}

              {selectedOrder.status === 'PAID' && (
                <Button
                  variant="primary"
                  size="md"
                  className="w-full"
                  isLoading={actionLoading}
                  leftIcon={<PackageCheck className="w-4 h-4" />}
                  onClick={handleComplete}
                >
                  Đánh Dấu Đã Giao Hàng Hoàn Tất
                </Button>
              )}

              {canCancelPaid &&
                (selectedOrder.status === 'PAID' || selectedOrder.status === 'COMPLETED') && (
                  <div className="pt-3 border-t border-border-default space-y-2">
                    <Button
                      variant="outline"
                      size="sm"
                      className="w-full"
                      onClick={() => setIsPartialRefundOpen((v) => !v)}
                    >
                      {isPartialRefundOpen ? 'Đóng hoàn trả từng món' : 'Hoàn trả một phần theo món'}
                    </Button>
                    {isPartialRefundOpen && (
                      <div className="p-3 rounded-lg bg-surface-subtle border border-border-subtle space-y-2.5 text-xs">
                        {selectedOrder.items.map((item) => {
                          const remaining = item.quantity - (item.refundedQuantity || 0);
                          if (remaining <= 0) return null;
                          return (
                            <div key={item.id} className="space-y-1.5 border-b border-border-subtle pb-2 last:border-0 last:pb-0">
                              <p className="font-medium text-ink">
                                {item.productTitle} (còn {remaining}/{item.quantity})
                              </p>
                              <div className="flex flex-wrap items-center gap-3">
                                <Input
                                  type="number"
                                  min={0}
                                  max={remaining}
                                  className="w-20"
                                  value={refundQtyByItem[item.id] ?? 0}
                                  onChange={(e) =>
                                    setRefundQtyByItem((prev) => ({
                                      ...prev,
                                      [item.id]: Math.min(remaining, Math.max(0, Number(e.target.value) || 0)),
                                    }))
                                  }
                                />
                                <Checkbox
                                  checked={restockByItem[item.id] ?? true}
                                  onChange={(checked) =>
                                    setRestockByItem((prev) => ({ ...prev, [item.id]: checked }))
                                  }
                                  label="Nhập lại kho"
                                />
                              </div>
                            </div>
                          );
                        })}
                        <FormField label="Lý do hoàn trả">
                          <Input
                            value={partialRefundReason}
                            onChange={(e) => setPartialRefundReason(e.target.value)}
                            placeholder="VD: Khách trả lại 1 món do không vừa..."
                          />
                        </FormField>
                        <Button
                          variant="primary"
                          size="sm"
                          className="w-full"
                          isLoading={actionLoading}
                          onClick={handlePartialRefund}
                        >
                          Xác nhận hoàn trả một phần
                        </Button>
                      </div>
                    )}
                  </div>
                )}

              {canCancelSelected && (
                <div className="pt-3 border-t border-border-default space-y-2">
                  {(selectedOrder.status === 'PAID' || selectedOrder.status === 'COMPLETED') && (
                    <FormField label="Phương thức hoàn tiền cho khách">
                      <Select
                        id="sale-cancel-refund-method"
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
                  <FormField label="Lý do hủy đơn (nếu hủy đơn đã thu tiền sẽ tự động hoàn tồn kho)">
                    <Textarea
                      rows={2}
                      value={cancelReason}
                      onChange={(e) => setCancelReason(e.target.value)}
                      placeholder="Khách đổi ý, hết size, sai thông tin..."
                    />
                  </FormField>
                  <Button
                    variant="destructive"
                    size="sm"
                    className="w-full"
                    isLoading={actionLoading}
                    leftIcon={<XCircle className="w-4 h-4" />}
                    onClick={() => setIsCancelConfirmOpen(true)}
                  >
                    Hủy Đơn Bán
                  </Button>
                </div>
              )}
            </div>
          </div>
        )}
      </Drawer>

      <ConfirmDialog
        isOpen={isCancelConfirmOpen}
        onClose={() => setIsCancelConfirmOpen(false)}
        onConfirm={handleCancel}
        isLoading={actionLoading}
        variant="danger"
        title={`Xác nhận hủy đơn ${selectedOrder?.publicCode || ''}?`}
        description={
          selectedOrder && (selectedOrder.status === 'PAID' || selectedOrder.status === 'COMPLETED')
            ? `Đơn đã thu ${formatVnd(selectedOrder.paidAmount)}. Hệ thống sẽ hoàn tồn kho và ghi nhận chi hoàn tiền (${cancelRefundMethod === 'CASH' ? 'Tiền mặt' : 'Chuyển khoản'}).`
            : 'Đơn chờ thanh toán sẽ bị hủy và giải phóng giữ hàng ngay lập tức.'
        }
        confirmLabel="Xác nhận hủy đơn"
      />

      {onClosePos && (
        <PosSaleDrawer
          shopId={shopId}
          shippingFee={shippingFee}
          freeShippingThreshold={freeShippingThreshold}
          isOpen={isPosOpen}
          onClose={onClosePos}
          onCreated={(created) => setOrders((prev) => [created, ...prev])}
        />
      )}
    </div>
  );
};
