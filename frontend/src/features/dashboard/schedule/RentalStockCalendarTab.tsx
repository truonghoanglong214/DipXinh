import React, { useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import type { InventoryRowDto } from '@/domains/catalog';
import { RENTAL_STATUS_META, type RentalOrderDto } from '@/domains/rental';
import { FilterToolbar } from '@/shared/patterns';
import { Badge, Button, Dialog } from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

export interface RentalStockCalendarTabProps {
  shopSlug: string;
  rentalRows: InventoryRowDto[];
  orders: RentalOrderDto[];
}

function toIsoDate(d: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

export const RentalStockCalendarTab: React.FC<RentalStockCalendarTabProps> = ({
  shopSlug,
  rentalRows,
  orders,
}) => {
  const navigate = useNavigate();
  const [startOffsetDays, setStartOffsetDays] = useState(0);
  const [search, setSearch] = useState('');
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

  const activeOrders = useMemo(
    () =>
      orders.filter(
        (o) => o.status !== 'CANCELLED' && o.status !== 'EXPIRED'
      ),
    [orders]
  );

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
        o.blockEndAt || new Date(new Date(o.returnDueAt).getTime() + 24 * 3600 * 1000).toISOString()
      ).getTime();
      return oStart < dayEndMs && oEnd > dayStartMs;
    });
  };

  return (
    <div className="space-y-4">
      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder="Lọc theo tên mẫu, SKU, Size..."
        extraControls={
          <div className="flex items-center gap-1.5">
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
        }
      />

      {filteredRows.length === 0 ? (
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
                      const bookedQty = occ.reduce(
                        (sum, o) =>
                          sum +
                          o.items
                            .filter((i) => i.variantId === row.variantId)
                            .reduce((s, i) => s + i.quantity, 0),
                        0
                      );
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
