import React, { useCallback, useEffect, useState } from 'react';
import { CheckCircle2, Plus, Trash2 } from 'lucide-react';
import {
  inventoryApi,
  type InventoryRowDto,
  type RentalUnitCondition,
  type RentalUnitDto,
} from '@/domains/catalog';
import {
  Badge,
  Button,
  ConfirmDialog,
  Drawer,
  Input,
  LoadingState,
  Select,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

export const UNIT_CONDITION_META: Record<
  RentalUnitCondition,
  { label: string; tone: 'success' | 'info' | 'warning' | 'danger' | 'neutral' }
> = {
  READY: { label: 'Sẵn sàng', tone: 'success' },
  OUT: { label: 'Đang cho thuê', tone: 'info' },
  CLEANING: { label: 'Đang giặt ủi', tone: 'warning' },
  ALTERATION: { label: 'Đang sửa đồ', tone: 'warning' },
  MAINTENANCE: { label: 'Đang bảo trì', tone: 'danger' },
  OUT_OF_SERVICE: { label: 'Ngưng phục vụ', tone: 'neutral' },
};

export interface RentalUnitsDrawerProps {
  shopId: string;
  row: InventoryRowDto | null;
  canManage: boolean;
  isOpen: boolean;
  onClose: () => void;
  onChanged: () => void;
}

export const RentalUnitsDrawer: React.FC<RentalUnitsDrawerProps> = ({
  shopId,
  row,
  canManage,
  isOpen,
  onClose,
  onChanged,
}) => {
  const { toast } = useToast();
  const [units, setUnits] = useState<RentalUnitDto[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [retiringUnit, setRetiringUnit] = useState<RentalUnitDto | null>(null);
  const [addCount, setAddCount] = useState(1);
  const [isAdding, setIsAdding] = useState(false);

  const loadUnits = useCallback(async () => {
    if (!shopId || !row?.variantId) return;
    setIsLoading(true);
    try {
      const data = await inventoryApi.listRentalUnits(shopId, { variantId: row.variantId });
      setUnits(data);
    } catch (err) {
      toast.error('Không thể tải danh sách từng chiếc', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [row?.variantId, shopId, toast]);

  useEffect(() => {
    if (isOpen && row?.variantId) {
      loadUnits();
    } else {
      setUnits([]);
    }
  }, [isOpen, loadUnits, row?.variantId]);

  const handleAddUnits = async () => {
    if (!row || addCount < 1) return;
    setIsAdding(true);
    try {
      await inventoryApi.createRentalUnits(shopId, {
        variantId: row.variantId,
        count: addCount,
      });
      toast.success(`Đã thêm ${addCount} chiếc mới`);
      setAddCount(1);
      await loadUnits();
      onChanged();
    } catch (err) {
      toast.error('Không thể thêm chiếc mới', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsAdding(false);
    }
  };

  const handleMarkReady = async (unit: RentalUnitDto) => {
    setBusyId(unit.id);
    try {
      await inventoryApi.markRentalUnitReady(shopId, unit.id);
      toast.success(`Chiếc ${unit.unitCode} đã sẵn sàng`);
      await loadUnits();
      onChanged();
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setBusyId(null);
    }
  };

  const handleConditionChange = async (unit: RentalUnitDto, condition: RentalUnitCondition) => {
    setBusyId(unit.id);
    try {
      await inventoryApi.updateRentalUnitCondition(shopId, unit.id, {
        physicalCondition: condition,
      });
      toast.success(`Đã chuyển ${unit.unitCode} sang ${UNIT_CONDITION_META[condition].label}`);
      await loadUnits();
      onChanged();
    } catch (err) {
      toast.error('Không thể đổi trạng thái', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setBusyId(null);
    }
  };

  const handleRetire = async (unit: RentalUnitDto) => {
    setBusyId(unit.id);
    try {
      await inventoryApi.retireRentalUnit(shopId, unit.id);
      toast.success(`Đã ngừng sử dụng chiếc ${unit.unitCode}`);
      setRetiringUnit(null);
      await loadUnits();
      onChanged();
    } catch (err) {
      toast.error('Không thể ngừng sử dụng chiếc này', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setBusyId(null);
    }
  };

  return (
    <>
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      size="lg"
      title={row ? `Chi tiết từng chiếc · ${row.productTitle}` : 'Chi tiết từng chiếc'}
      description={
        row
          ? `Size ${row.sizeLabel || 'Free'} · ${row.colorLabel || 'Mặc định'} · SKU: ${row.variantSku}`
          : undefined
      }
      footer={
        <Button variant="outline" size="sm" onClick={onClose}>
          Đóng
        </Button>
      }
    >
      <div className="space-y-4">
        {canManage && row && (
          <div className="p-3.5 rounded-xl bg-surface-subtle border border-border-default flex flex-wrap items-center justify-between gap-3">
            <div>
              <p className="text-xs font-semibold text-ink">Thêm chiếc mới vào kho thuê</p>
              <p className="text-[11px] text-ink-muted">
                Hệ thống tự sinh mã chiếc tiếp theo ({row.variantSku}-XX) và đồng bộ tồn kho.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <Input
                type="number"
                min={1}
                max={20}
                sizeVariant="sm"
                className="w-20 font-mono"
                value={addCount}
                onChange={(e) => setAddCount(Math.max(1, Math.min(20, Number(e.target.value) || 1)))}
                aria-label="Số chiếc thêm"
              />
              <Button
                variant="primary"
                size="sm"
                leftIcon={<Plus className="w-3.5 h-3.5" />}
                isLoading={isAdding}
                onClick={handleAddUnits}
              >
                Thêm chiếc
              </Button>
            </div>
          </div>
        )}

        {isLoading ? (
          <LoadingState message="Đang tải danh sách từng chiếc..." />
        ) : units.length === 0 ? (
          <div className="p-8 rounded-xl border border-dashed border-border-default text-center text-xs text-ink-muted">
            Chưa có chiếc nào trong kho thuê cho biến thể này.
          </div>
        ) : (
          <div className="space-y-2.5">
            {units.map((u) => {
              const meta = UNIT_CONDITION_META[u.physicalCondition] || UNIT_CONDITION_META.READY;
              const isOut = u.physicalCondition === 'OUT';
              const isBusy = busyId === u.id;
              return (
                <div
                  key={u.id}
                  className="p-3.5 rounded-xl border border-border-default bg-surface flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                >
                  <div className="space-y-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-xs font-bold text-ink">{u.unitCode}</span>
                      <Badge tone={meta.tone} size="sm" withDot>
                        {meta.label}
                      </Badge>
                      {u.activeOrderCode && (
                        <span className="text-[11px] font-mono text-primary font-semibold">
                          Đơn #{u.activeOrderCode}
                        </span>
                      )}
                    </div>
                    {u.activeCustomerName && (
                      <p className="text-xs text-ink-muted">
                        Khách: <strong className="text-ink">{u.activeCustomerName}</strong>
                        {u.activeReturnDueAt && ` · Hẹn trả ${formatDateTimeVi(u.activeReturnDueAt)}`}
                      </p>
                    )}
                    {!isOut && u.physicalCondition === 'CLEANING' && u.actualReadyAt && (
                      <p className="text-[11px] text-ink-muted">
                        Dự kiến giặt xong: <span className="font-mono">{formatDateTimeVi(u.actualReadyAt)}</span>
                      </p>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-2 shrink-0">
                    {u.physicalCondition === 'CLEANING' && (
                      <Button
                        variant="primary"
                        size="sm"
                        leftIcon={<CheckCircle2 className="w-3.5 h-3.5" />}
                        disabled={isBusy}
                        onClick={() => handleMarkReady(u)}
                      >
                        Giặt xong
                      </Button>
                    )}
                    {canManage && !isOut && (
                      <>
                        <div className="w-36">
                          <Select
                            sizeVariant="sm"
                            aria-label={`Đổi trạng thái ${u.unitCode}`}
                            value={u.physicalCondition}
                            disabled={isBusy}
                            onChange={(e) =>
                              handleConditionChange(u, e.target.value as RentalUnitCondition)
                            }
                            options={[
                              { value: 'READY', label: 'Sẵn sàng' },
                              { value: 'CLEANING', label: 'Đang giặt ủi' },
                              { value: 'ALTERATION', label: 'Đang sửa đồ' },
                              { value: 'MAINTENANCE', label: 'Đang bảo trì' },
                              { value: 'OUT_OF_SERVICE', label: 'Ngưng phục vụ' },
                            ]}
                          />
                        </div>
                        <Button
                          variant="ghost"
                          size="iconSm"
                          aria-label={`Ngừng sử dụng ${u.unitCode}`}
                          title="Ngừng sử dụng chiếc này"
                          disabled={isBusy}
                          onClick={() => setRetiringUnit(u)}
                        >
                          <Trash2 className="w-3.5 h-3.5 text-status-danger" />
                        </Button>
                      </>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </div>
    </Drawer>

    <ConfirmDialog
      isOpen={Boolean(retiringUnit)}
      onClose={() => setRetiringUnit(null)}
      onConfirm={() => {
        if (retiringUnit) void handleRetire(retiringUnit);
      }}
      isLoading={Boolean(retiringUnit && busyId === retiringUnit.id)}
      variant="danger"
      title={`Ngừng sử dụng chiếc ${retiringUnit?.unitCode || ''}?`}
      description="Chiếc vật lý này sẽ được đánh dấu OUT_OF_SERVICE và giảm khỏi tồn kho cho thuê khả dụng."
      confirmLabel="Xác nhận ngừng sử dụng"
    />
  </>
  );
};
