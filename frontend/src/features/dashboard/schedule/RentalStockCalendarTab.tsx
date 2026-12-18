import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import {
  inventoryApi,
  type InventoryRowDto,
  type RentalUnitScheduleRowDto,
} from '@/domains/catalog';
import { RENTAL_STATUS_META, type RentalOrderDto } from '@/domains/rental';
import { FilterToolbar } from '@/shared/patterns';
import { Badge, Button, Dialog, LoadingState, SegmentedControl } from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';
import { UNIT_CONDITION_META } from '../inventory/RentalUnitsDrawer';

export interface RentalStockCalendarTabProps {
  shopId: string;
  shopSlug: string;
  postReturnBufferHours?: number;
  rentalRows: InventoryRowDto[];
  orders: RentalOrderDto[];
}

function toIsoDate(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export const RentalStockCalendarTab: React.FC<RentalStockCalendarTabProps> = ({
  shopId,
  shopSlug,
  postReturnBufferHours = 24,
  rentalRows,
  orders,
}) => {
  const navigate = useNavigate();
  const [viewMode, setViewMode] = useState<'UNITS' | 'VARIANTS'>('UNITS');
  const [startOffsetDays, setStartOffsetDays] = useState(0);
  const [search, setSearch] = useState('');
  const [unitRows, setUnitRows] = useState<RentalUnitScheduleRowDto[]>([]);
  const [isLoadingUnits, setIsLoadingUnits] = useState(false);
  const [inspectCell, setInspectCell] = useState<{
    title: string;
    dateLabel: string;
    orders: RentalOrderDto[];
  } | null>(null);

  const days = useMemo(() => {
    const base = new Date();
    base.setHours(0, 0, 0, 0);
    const weekdays = ['CN', 'T2', 'T3', 'T4', 'T5', 'T6', 'T7'];
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(base.getTime() + (startOffsetDays + i) * 24 * 3600 * 1000);
      const end = new Date(d.getTime() + 24 * 3600 * 1000);
      const pad = (n: number) => String(n).padStart(2, '0');
      return {
        iso: toIsoDate(d),
        label: `${weekdays[d.getDay()]} ${pad(d.getDate())}/${pad(d.getMonth() + 1)}`,
        startMs: d.getTime(),
        endMs: end.getTime(),
      };
    });
  }, [startOffsetDays]);

  useEffect(() => {
    if (!shopId || viewMode !== 'UNITS' || days.length === 0) return;
    let active = true;
    setIsLoadingUnits(true);
    inventoryApi
      .getRentalUnitSchedule(shopId, {
        from: new Date(days[0].startMs).toISOString(),
        to: new Date(days[days.length - 1].endMs).toISOString(),
      })
      .then((res) => {
        if (active) setUnitRows(res.units || []);
      })
      .catch(() => {
        if (active) setUnitRows([]);
      })
      .finally(() => {
        if (active) setIsLoadingUnits(false);
      });
    return () => {
      active = false;
    };
  }, [days, shopId, viewMode]);

  const filteredUnitRows = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return unitRows;
    return unitRows.filter(
      (u) =>
        u.unitCode.toLowerCase().includes(q) ||
        u.productTitle.toLowerCase().includes(q) ||
        u.variantSku.toLowerCase().includes(q) ||
        (u.sizeLabel || '').toLowerCase().includes(q) ||
        (u.activeCustomerName || '').toLowerCase().includes(q)
    );
  }, [search, unitRows]);

  const activeOrders = useMemo(() => {
    const nowMs = Date.now();
    return orders.filter((o) => {
      if (o.status === 'CANCELLED' || o.status === 'EXPIRED') return false;
      if (
        o.status === 'PENDING_PAYMENT' &&
        o.holdStage === 'AWAITING_TRANSFER' &&
        o.holdExpiresAt &&
        new Date(o.holdExpiresAt).getTime() <= nowMs
      ) {
        return false;
      }
      return true;
    });
  }, [orders]);

  const filteredRows = useMemo(() => {
    const q = search.trim().toLowerCase();
    if (!q) return rentalRows;
    return rentalRows.filter(
      (r) =>
        r.productTitle.toLowerCase().includes(q) ||
        r.variantSku.toLowerCase().includes(q) ||
        (r.sizeLabel || '').toLowerCase().includes(q)
    );
  }, [rentalRows, search]);

  const getOccupyingOrders = (variantId: string, dayStartMs: number, dayEndMs: number) => {
    return activeOrders.filter((o) => {
      const hasVariant = o.items.some((i) => i.variantId === variantId);
      if (!hasVariant) return false;
      const oStart = new Date(o.pickupAt).getTime();
      const oEnd = new Date(
        o.blockEndAt ||
          new Date(
            new Date(o.returnDueAt).getTime() + postReturnBufferHours * 3600 * 1000
          ).toISOString()
      ).getTime();
      return oStart < dayEndMs && oEnd > dayStartMs;
    });
  };

  const getPeakBookedQty = (
    variantId: string,
    occ: RentalOrderDto[],
    dayStartMs: number,
    dayEndMs: number
  ) => {
    if (occ.length === 0) return 0;
    const events: Array<{ t: number; delta: number }> = [];
    for (const o of occ) {
      const qty = o.items
        .filter((i) => i.variantId === variantId)
        .reduce((s, i) => s + i.quantity, 0);
      if (qty <= 0) continue;
      const start = Math.max(dayStartMs, new Date(o.pickupAt).getTime());
      const end = Math.min(
        dayEndMs,
        new Date(
          o.blockEndAt ||
            new Date(
              new Date(o.returnDueAt).getTime() + postReturnBufferHours * 3600 * 1000
            ).toISOString()
        ).getTime()
      );
      if (end > start) {
        events.push({ t: start, delta: qty });
        events.push({ t: end, delta: -qty });
      }
    }
    events.sort((a, b) => (a.t !== b.t ? a.t - b.t : a.delta - b.delta));
    let cur = 0;
    let peak = 0;
    for (const ev of events) {
      cur += ev.delta;
      if (cur > peak) peak = cur;
    }
    return peak;
  };

  return (
    <div className="space-y-4">
      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder={
          viewMode === 'UNITS'
            ? 'Lọc mã chiếc (#-01), tên mẫu, size, khách đang thuê...'
            : 'Lọc theo tên mẫu, SKU, Size...'
        }
        extraControls={
          <div className="flex flex-wrap items-center gap-2">
            <SegmentedControl
              ariaLabel="Chế độ xem lịch tồn thuê"
              size="sm"
              value={viewMode}
              onChange={(v) => setViewMode(v as 'UNITS' | 'VARIANTS')}
              options={[
                { value: 'UNITS', label: 'Theo Từng Chiếc' },
                { value: 'VARIANTS', label: 'Theo Biến thể' },
              ]}
            />
            <div className="flex flex-wrap items-center gap-1.5">
              <Button
                variant="outline"
                size="sm"
                leftIcon={<ChevronLeft className="w-3.5 h-3.5" />}
                onClick={() => setStartOffsetDays((d) => d - 7)}
              >
                7 ngày trước
              </Button>
              <Button
                variant="ghost"
                size="sm"
                onClick={() => setStartOffsetDays(0)}
              >
                Hôm nay
              </Button>
              <Button
                variant="outline"
                size="sm"
                rightIcon={<ChevronRight className="w-3.5 h-3.5" />}
                onClick={() => setStartOffsetDays((d) => d + 7)}
              >
                7 ngày tới
              </Button>
            </div>
          </div>
        }
      />

      {viewMode === 'UNITS' ? (
        isLoadingUnits ? (
          <LoadingState message="Đang tải lịch từng chiếc..." />
        ) : filteredUnitRows.length === 0 ? (
          <div className="p-10 rounded-xl border border-dashed border-border-default text-center text-xs text-ink-muted">
            Chưa có chiếc đồ thuê nào khớp bộ lọc.
          </div>
        ) : (
          <div className="rounded-xl border border-border-default bg-surface overflow-x-auto">
            <table className="w-full border-collapse text-xs">
              <thead>
                <tr className="bg-surface-subtle border-b border-border-default text-ink-muted">
                  <th className="text-left p-3 font-semibold min-w-[230px] sticky left-0 bg-surface-subtle z-10">
                    Mã chiếc · Sản phẩm
                  </th>
                  {days.map((d) => (
                    <th key={d.iso} className="text-center p-3 font-mono font-semibold min-w-[100px]">
                      {d.label}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-border-subtle">
                {filteredUnitRows.map((unit) => {
                  const condMeta =
                    UNIT_CONDITION_META[unit.physicalCondition] || UNIT_CONDITION_META.READY;
                  return (
                    <tr key={unit.unitId} className="hover:bg-surface-subtle/40">
                      <td className="p-3 sticky left-0 bg-surface z-10 border-r border-border-subtle">
                        <div className="flex items-center justify-between gap-2">
                          <span className="font-mono font-bold text-ink">{unit.unitCode}</span>
                          <Badge tone={condMeta.tone} size="sm">
                            {condMeta.label}
                          </Badge>
                        </div>
                        <p className="text-[11px] font-medium text-ink truncate max-w-[220px] mt-0.5">
                          {unit.productTitle}
                        </p>
                        <p className="text-[10px] text-ink-muted">
                          Size {unit.sizeLabel || 'Free'} · {unit.colorLabel || 'Mặc định'}
                          {unit.activeCustomerName ? ` · ${unit.activeCustomerName}` : ''}
                        </p>
                      </td>
                      {days.map((d) => {
                        const hit = unit.busyBlocks.find((b) => {
                          const s = new Date(b.startAt).getTime();
                          const e = new Date(b.endAt).getTime();
                          return s < d.endMs && e > d.startMs;
                        });
                        if (!hit) {
                          return (
                            <td key={d.iso} className="p-2 text-center">
                              <span className="inline-flex w-full justify-center py-1.5 px-2 rounded-lg border bg-status-success-soft/70 text-status-success-text border-status-success-border font-medium text-[11px]">
                                Trống
                              </span>
                            </td>
                          );
                        }
                        const blockStyle =
                          hit.type === 'OUT'
                            ? 'bg-status-info-soft text-status-info-text border-status-info-border'
                            : hit.type === 'CLEANING'
                              ? 'bg-status-warning-soft/80 text-status-warning-text border-status-warning-border'
                              : 'bg-status-danger-soft/70 text-status-danger-text border-status-danger-border';
                        const blockLabel =
                          hit.type === 'OUT'
                            ? 'Đang thuê'
                            : hit.type === 'CLEANING'
                              ? 'Giặt ủi'
                              : hit.type === 'ALTERATION'
                                ? 'Đang sửa'
                                : 'Bảo trì';

                        return (
                          <td key={d.iso} className="p-2 text-center">
                            {hit.orderId ? (
                              <button
                                type="button"
                                onClick={() =>
                                  navigate(`/dashboard/${shopSlug}/orders?orderId=${hit.orderId}`)
                                }
                                title={`${hit.orderCode || ''} · ${hit.customerName || ''}`}
                                className={`w-full py-1.5 px-2 rounded-lg border font-medium text-[11px] cursor-pointer hover:opacity-85 ${blockStyle}`}
                              >
                                {blockLabel}
                              </button>
                            ) : (
                              <span
                                className={`inline-flex w-full justify-center py-1.5 px-2 rounded-lg border font-medium text-[11px] ${blockStyle}`}
                              >
                                {blockLabel}
                              </span>
                            )}
                          </td>
                        );
                      })}
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )
      ) : filteredRows.length === 0 ? (
        <div className="p-10 rounded-xl border border-dashed border-border-default text-center text-xs text-ink-muted">
          Chưa có biến thể cho thuê để hiển thị lịch.
        </div>
      ) : (
        <div className="rounded-xl border border-border-default bg-surface overflow-x-auto">
          <table className="w-full border-collapse text-xs">
            <thead>
              <tr className="bg-surface-subtle border-b border-border-default text-ink-muted">
                <th className="text-left p-3 font-semibold min-w-[200px] sticky left-0 bg-surface-subtle z-10">
                  Sản phẩm · Size / Màu
                </th>
                {days.map((d) => (
                  <th key={d.iso} className="text-center p-3 font-mono font-semibold min-w-[96px]">
                    {d.label}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody className="divide-y divide-border-subtle">
              {filteredRows.map((row) => {
                const usable = row.rentalStock.usableQuantity;
                return (
                  <tr key={row.variantId} className="hover:bg-surface-subtle/40">
                    <td className="p-3 sticky left-0 bg-surface z-10 border-r border-border-subtle">
                      <p className="font-semibold text-ink truncate max-w-[220px]">
                        {row.productTitle}
                      </p>
                      <p className="text-[11px] text-ink-muted">
                        Size {row.sizeLabel || 'Free'} · {row.colorLabel || 'Mặc định'} ·{' '}
                        <span className="font-mono">Khả dụng: {usable}</span>
                      </p>
                    </td>
                    {days.map((d) => {
                      const occ = getOccupyingOrders(row.variantId, d.startMs, d.endMs);
                      const bookedQty = getPeakBookedQty(row.variantId, occ, d.startMs, d.endMs);
                      const avail = Math.max(0, usable - bookedQty);
                      const cellClass =
                        avail === 0
                          ? 'bg-status-danger-soft/60 text-status-danger-text border-status-danger-border'
                          : avail === 1
                            ? 'bg-status-warning-soft/70 text-status-warning-text border-status-warning-border'
                            : 'bg-status-success-soft/70 text-status-success-text border-status-success-border';

                      return (
                        <td key={d.iso} className="p-2 text-center">
                          <button
                            type="button"
                            onClick={() =>
                              occ.length > 0 &&
                              setInspectCell({
                                title: `${row.productTitle} (Size ${row.sizeLabel || 'Free'})`,
                                dateLabel: d.label,
                                orders: occ,
                              })
                            }
                            className={`w-full py-1.5 px-2 rounded-lg border font-mono text-[11px] font-semibold ${cellClass} ${
                              occ.length > 0 ? 'cursor-pointer hover:opacity-85' : 'cursor-default'
                            }`}
                            title={
                              occ.length > 0
                                ? `Bấm xem ${occ.length} đơn đang chiếm lịch`
                                : 'Chưa có đơn đặt'
                            }
                          >
                            {avail}/{usable}
                          </button>
                        </td>
                      );
                    })}
                  </tr>
                );
              })}
            </tbody>
          </table>
        </div>
      )}

      <Dialog
        isOpen={Boolean(inspectCell)}
        onClose={() => setInspectCell(null)}
        title={`Đơn chiếm lịch ngày ${inspectCell?.dateLabel || ''}`}
        description={inspectCell?.title || ''}
      >
        <div className="space-y-2.5">
          {inspectCell?.orders.map((o) => {
            const meta = RENTAL_STATUS_META[o.status];
            return (
              <button
                key={o.id}
                type="button"
                onClick={() => {
                  setInspectCell(null);
                  navigate(`/dashboard/${shopSlug}/orders?orderId=${o.id}`);
                }}
                className="w-full p-3 rounded-xl border border-border-default hover:bg-surface-subtle text-left text-xs space-y-1 cursor-pointer"
              >
                <div className="flex items-center justify-between">
                  <strong className="font-mono text-primary">{o.publicCode}</strong>
                  <Badge tone={meta.tone} size="sm">
                    {meta.label}
                  </Badge>
                </div>
                <p className="text-ink font-medium">{o.customer?.contactName}</p>
                <p className="text-ink-muted font-mono">
                  {formatDateTimeVi(o.pickupAt)} → {formatDateTimeVi(o.returnDueAt)}
                </p>
              </button>
            );
          })}
        </div>
      </Dialog>
    </div>
  );
};
