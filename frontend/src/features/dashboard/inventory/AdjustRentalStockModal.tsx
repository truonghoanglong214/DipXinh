import React, { useEffect, useState } from 'react';
import { inventoryApi, type InventoryRowDto } from '@/domains/catalog';
import { Button, Dialog, FormField, Input, useToast } from '@/shared/ui';

export interface AdjustRentalStockModalProps {
  shopId: string;
  row: InventoryRowDto | null;
  isOpen: boolean;
  onClose: () => void;
  onAdjusted: () => void;
}

export const AdjustRentalStockModal: React.FC<AdjustRentalStockModalProps> = ({
  shopId,
  row,
  isOpen,
  onClose,
  onAdjusted,
}) => {
  const { toast } = useToast();
  const [totalDelta, setTotalDelta] = useState(0);
  const [maintenanceDelta, setMaintenanceDelta] = useState(0);
  const [reason, setReason] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (isOpen) {
      setTotalDelta(0);
      setMaintenanceDelta(0);
      setReason('');
      setErrorMsg(null);
    }
  }, [isOpen, row]);

  if (!row) return null;

  const previewTotal = row.rentalStock.quantityTotal + totalDelta;
  const previewMaint = row.rentalStock.quantityMaintenance + maintenanceDelta;
  const previewUsable = Math.max(0, previewTotal - previewMaint);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!Number.isFinite(totalDelta) || !Number.isFinite(maintenanceDelta)) {
      setErrorMsg('Giá trị điều chỉnh không hợp lệ.');
      return;
    }
    if (totalDelta === 0 && maintenanceDelta === 0) {
      setErrorMsg('Vui lòng nhập số lượng thay đổi khác 0.');
      return;
    }
    if (previewTotal < 0 || previewMaint < 0 || previewMaint > previewTotal) {
      setErrorMsg('Tồn tổng và số lượng bảo trì phải >= 0 và bảo trì không vượt quá tổng tồn.');
      return;
    }
    if (!reason.trim()) {
      setErrorMsg('Vui lòng nhập lý do điều chỉnh tồn kho.');
      return;
    }
    setIsSubmitting(true);
    try {
      await inventoryApi.adjustRentalStock(shopId, row.variantId, {
        totalDelta,
        maintenanceDelta,
        reason: reason.trim(),
      });
      toast.success('Đã cập nhật tồn kho cho thuê');
      onAdjusted();
      onClose();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể điều chỉnh tồn kho.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      title={`Điều chỉnh tồn cho thuê — ${row.productTitle}`}
      description={`Biến thể: Size ${row.sizeLabel || 'Free'} · ${row.colorLabel || 'Mặc định'} (${row.variantSku})`}
      footer={
        <>
          <Button variant="ghost" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            type="submit"
            form="adjust-rental-stock-form"
            variant="primary"
            size="sm"
            isLoading={isSubmitting}
          >
            Lưu điều chỉnh
          </Button>
        </>
      }
    >
      <form id="adjust-rental-stock-form" onSubmit={handleSubmit} className="space-y-4">
        <div className="grid grid-cols-3 gap-2 p-3 rounded-lg bg-surface-subtle border border-border-default text-center text-xs">
          <div>
            <span className="text-ink-muted block">Tổng mới</span>
            <strong className="font-mono text-sm text-ink">{previewTotal}</strong>
          </div>
          <div>
            <span className="text-ink-muted block">Bảo trì mới</span>
            <strong className="font-mono text-sm text-status-warning-text">{previewMaint}</strong>
          </div>
          <div>
            <span className="text-ink-muted block">Khả dụng</span>
            <strong className="font-mono text-sm text-status-success-text">{previewUsable}</strong>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FormField
            label="Thay đổi tổng số chiếc (+/-)"
            helperText={`Hiện tại: ${row.rentalStock.quantityTotal} chiếc`}
          >
            <Input
              id="adj-total-delta"
              type="number"
              value={totalDelta}
              onChange={(e) => setTotalDelta(Number(e.target.value) || 0)}
            />
          </FormField>
          <FormField
            label="Thay đổi số chiếc bảo trì (+/-)"
            helperText={`Hiện tại: ${row.rentalStock.quantityMaintenance} chiếc`}
          >
            <Input
              id="adj-maint-delta"
              type="number"
              value={maintenanceDelta}
              onChange={(e) => setMaintenanceDelta(Number(e.target.value) || 0)}
            />
          </FormField>
        </div>

        <FormField label="Lý do điều chỉnh" required>
          <Input
            id="adj-rental-reason"
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            placeholder="VD: Nhập thêm 2 bộ mới / Chuyển 1 bộ đi sửa khóa kéo"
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
