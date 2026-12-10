import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  CalendarClock,
  ClipboardList,
  QrCode,
  Search,
  User,
  Wallet,
} from 'lucide-react';
import { demoStore } from '@/devtools/demo-store';
import type { Shop } from '@/shared/model/domain';
import { Badge, Dialog, Input } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface QuickLookupDialogProps {
  isOpen: boolean;
  onClose: () => void;
  shop: Shop;
}

/**
 * Global Command & QR Quick Lookup (`Cmd+K` / `Ctrl+K`) inside Shop Dashboard.
 * Searches across active shop's Rental Orders, QR Units, and Customer Profiles.
 */
export const QuickLookupDialog: React.FC<QuickLookupDialogProps> = ({
  isOpen,
  onClose,
  shop,
}) => {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!isOpen) {
      setQuery('');
    }
  }, [isOpen]);

  const state = demoStore.getState();
  const normalizedQuery = query.trim().toLowerCase();

  const results = useMemo(() => {
    if (!normalizedQuery) {
      return { orders: [], units: [], customers: [] };
    }

    const shopProducts = state.products.filter((p) => p.shopId === shop.id);
    const productById = new Map(shopProducts.map((p) => [p.id, p]));

    const orders = state.orders
      .filter(
        (o) =>
          o.shopId === shop.id &&
          (o.code.toLowerCase().includes(normalizedQuery) ||
            o.customer.name.toLowerCase().includes(normalizedQuery) ||
            o.customer.phone.replace(/\s+/g, '').includes(normalizedQuery.replace(/\s+/g, '')) ||
            o.items.some((item) =>
              (item.assignedQrCode || '').toLowerCase().includes(normalizedQuery)
            ))
      )
      .slice(0, 5);

    const units = state.rentalUnits
      .filter((u) => {
        const prod = productById.get(u.productId);
        if (!prod) return false;
        return (
          u.qrCode.toLowerCase().includes(normalizedQuery) ||
          prod.title.toLowerCase().includes(normalizedQuery) ||
          u.color.toLowerCase().includes(normalizedQuery)
        );
      })
      .map((unit) => ({ unit, productTitle: productById.get(unit.productId)?.title || '' }))
      .slice(0, 5);

    const customers = state.customers
      .filter(
        (c) =>
          c.shopId === shop.id &&
          (c.name.toLowerCase().includes(normalizedQuery) ||
            c.phone.replace(/\s+/g, '').includes(normalizedQuery.replace(/\s+/g, '')) ||
            (c.email || '').toLowerCase().includes(normalizedQuery))
      )
      .slice(0, 4);

    return { orders, units, customers };
  }, [normalizedQuery, shop.id, state.customers, state.orders, state.products, state.rentalUnits]);

  const totalMatches =
    results.orders.length + results.units.length + results.customers.length;

  const go = (path: string) => {
    onClose();
    navigate(path);
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      maxWidth="lg"
      initialFocusRef={inputRef}
      title="Tra cứu nhanh QR, Đơn thuê & Khách hàng"
      description={`Phạm vi cửa hàng: ${shop.name} · Phím tắt ⌘K / Ctrl+K`}
    >
      <div className="space-y-4">
        <Input
          ref={inputRef}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Nhập mã QR (VD: DX-AUR-01), mã đơn (ORD-8801), tên hoặc SĐT khách..."
          leftIcon={<Search className="w-4 h-4 text-primary" />}
        />

        {!normalizedQuery ? (
          <div className="space-y-2">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
              Lối tắt tác nghiệp nhanh
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2">
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/orders?mode=fulfilment`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <QrCode className="w-4 h-4 text-primary" />
                  Mở Trạm Quét Giao / Nhận Trả QR
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/schedule`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <CalendarClock className="w-4 h-4 text-primary" />
                  Kiểm tra Lịch Khả Dụng &amp; Thử Đồ
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/orders`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <ClipboardList className="w-4 h-4 text-primary" />
                  Danh sách Đơn Thuê &amp; Duyệt Cọc
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/finance`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <Wallet className="w-4 h-4 text-primary" />
                  Sổ Cái Tiền Cọc &amp; Đối Soát
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
            </div>
          </div>
        ) : totalMatches === 0 ? (
          <div className="py-8 text-center text-xs text-ink-muted">
            Không tìm thấy mã QR, đơn hàng hoặc khách hàng khớp với{' '}
            <strong className="text-ink">&ldquo;{query}&rdquo;</strong>.
          </div>
        ) : (
          <div className="space-y-4 max-h-80 overflow-y-auto pr-1">
            {results.orders.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Đơn thuê ({results.orders.length})
                </span>
                {results.orders.map((order) => (
                  <button
                    key={order.id}
                    type="button"
                    onClick={() => go(`/dashboard/${shop.slug}/orders?orderId=${order.id}`)}
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-primary">
                          {order.code}
                        </span>
                        <span className="text-xs font-medium text-ink truncate">
                          {order.customer.name}
                        </span>
                      </div>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        {order.customer.phone} · {formatVnd(order.rentalTotal)}
                      </span>
                    </div>
                    <Badge tone="neutral" size="sm">
                      {order.status}
                    </Badge>
                  </button>
                ))}
              </div>
            )}

            {results.units.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Mã QR Thực Thể ({results.units.length})
                </span>
                {results.units.map(({ unit, productTitle }) => (
                  <button
                    key={unit.id}
                    type="button"
                    onClick={() =>
                      go(`/dashboard/${shop.slug}/inventory?qr=${encodeURIComponent(unit.qrCode)}`)
                    }
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-primary">
                          {unit.qrCode}
                        </span>
                        <span className="text-xs font-medium text-ink truncate">
                          {productTitle}
                        </span>
                      </div>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        Size {unit.size} · {unit.color}
                      </span>
                    </div>
                    <Badge
                      tone={
                        unit.physicalStatus === 'READY'
                          ? 'success'
                          : unit.physicalStatus === 'RENTED'
                            ? 'primary'
                            : 'warning'
                      }
                      size="sm"
                    >
                      {unit.physicalStatus}
                    </Badge>
                  </button>
                ))}
              </div>
            )}

            {results.customers.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Khách hàng ({results.customers.length})
                </span>
                {results.customers.map((customer) => (
                  <button
                    key={customer.id}
                    type="button"
                    onClick={() =>
                      go(
                        `/dashboard/${shop.slug}/customers-staff?customer=${encodeURIComponent(customer.id)}`
                      )
                    }
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="flex items-center gap-2.5 min-w-0">
                      <User className="w-4 h-4 text-ink-muted shrink-0" />
                      <div className="min-w-0">
                        <span className="text-xs font-medium text-ink block truncate">
                          {customer.name}
                        </span>
                        <span className="text-[11px] text-ink-muted font-mono">
                          {customer.phone}
                        </span>
                      </div>
                    </div>
                    <span className="text-[11px] text-ink-muted shrink-0">
                      {customer.totalRentals} lượt thuê
                    </span>
                  </button>
                ))}
              </div>
            )}
          </div>
        )}
      </div>
    </Dialog>
  );
};
