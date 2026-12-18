import React, { useEffect, useState } from 'react';
import { inventoryApi, type InventoryRowDto } from '@/domains/catalog';
import { Button, Dialog, FormField, Input, useToast } from '@/shared/ui';

export interface AdjustSaleStockModalProps {
  shopId: string;
  row: InventoryRowDto | null;
  isOpen: boolean;
  onClose: () => void;
  onAdjusted: () => void;
}

export const AdjustSaleStockModal: React.FC<AdjustSaleStockModalProps> = ({
  shopId,
  row,
  isOpen,
  onClose,
  onAdjusted,
}) => {
  const { toast } = useToast();
  const [quantityDelta, setQuantityDelta] = useState(0);
  const [reason, setReason] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (isOpen) {
      setQuantityDelta(0);
      setReason('');
      setErrorMsg(null);
    }
  }, [isOpen, row]);

  if (!row) return null;

  const previewOnHand = row.saleStock.quantityOnHand + quantityDelta;
  const previewAvailable = Math.max(0, previewOnHand - row.saleStock.quantityReserved);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!Number.isFinite(quantityDelta) || quantityDelta === 0) {
      setErrorMsg('Số lượng điều chỉnh phải khác 0.');
      return;
    }
    if (previewOnHand < row.saleStock.quantityReserved) {
      setErrorMsg('Tồn thực tế sau điều chỉnh không được nhỏ hơn số lượng đang giữ đơn.');
      return;
    }
    if (!reason.trim()) {
      setErrorMsg('Vui lòng nhập lý do nhập/kiểm kê kho bán.');
      return;
    }
    setIsSubmitting(true);
    try {
      await inventoryApi.adjustSaleStock(shopId, row.variantId, {
        quantityDelta,
        reason: reason.trim(),
      });
      toast.success('Đã cập nhật tồn kho bán');
      onAdjusted();
      onClose();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể điều chỉnh tồn kho bán.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      title={`Nhập / Kiểm kê kho bán — ${row.productTitle}`}
      description={`Biến thể: Size ${row.sizeLabel || 'Free'} · ${row.colorLabel || 'Mặc định'}`}
      footer={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            type="submit"
            form="adjust-sale-stock-form"
            variant="primary"
            size="sm"
            isLoading={isSubmitting}
          >
            Lưu tồn kho bán
          </Button>
        </>
      }
    >
      <form id="adjust-sale-stock-form" onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-3 gap-2 p-3 rounded-lg bg-surface-subtle border border-border-default text-center text-xs">
          <div>
            <span className="text-ink-muted block">Tồn thực mới</span>
            <strong className="font-mono text-sm text-ink">{previewOnHand}</strong>
          </div>
          <div>
            <span className="text-ink-muted block">Đang giữ đơn</span>
            <strong className="font-mono text-sm text-status-warning-text">
              {row.saleStock.quantityReserved}
            </strong>
          </div>
          <div>
            <span className="text-ink-muted block">Còn bán được</span>
            <strong className="font-mono text-sm text-status-success-text">{previewAvailable}</strong>
          </div>
        </div>

        <FormField
          label="Số lượng thay đổi (+/-)"
          helperText={`Hiện tại đang có: ${row.saleStock.quantityOnHand} chiếc`}
          required
        >
          <Input
            id="adj-sale-delta"
            type="number"
            value={quantityDelta}
            onChange={(e) => setQuantityDelta(Number(e.target.value) || 0)}
            required
          />
        </FormField>

        <FormField label="Lý do nhập / kiểm kê" required>
          <Input
            id="adj-sale-reason"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="VD: Nhập lô mới từ xưởng may (+5)"
            required
          />
        </FormField>

        {errorMsg && (
          <p role="alert" className="text-xs text-status-danger-text">
            {errorMsg}
          </p>
        )}
      </form>
    </Dialog>
  );
};
