import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  CalendarClock,
  ClipboardList,
  Package,
  Plus,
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
 * Global Command Quick Lookup (`Cmd+K` / `Ctrl+K`) inside Shop Dashboard.
 * Searches across active shop's Rental Orders, Products/Variants, and Customer Profiles.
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
      return { orders: [], products: [], customers: [] };
    }

    const orders = state.orders
      .filter(
        (o) =>
          o.shopId === shop.id &&
          (o.code.toLowerCase().includes(normalizedQuery) ||
            o.customer.name.toLowerCase().includes(normalizedQuery) ||
            o.customer.phone.replace(/\s+/g, '').includes(normalizedQuery.replace(/\s+/g, '')))
      )
      .slice(0, 5);

    const products = state.products
      .filter(
        (p) =>
          p.shopId === shop.id &&
          (p.title.toLowerCase().includes(normalizedQuery) ||
            p.category.toLowerCase().includes(normalizedQuery) ||
            p.id.toLowerCase().includes(normalizedQuery))
      )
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

    return { orders, products, customers };
  }, [normalizedQuery, shop.id, state.customers, state.orders, state.products]);

  const totalMatches =
    results.orders.length + results.products.length + results.customers.length;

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
      title="Tra cứu nhanh Đơn thuê, Sản phẩm & Khách hàng"
      description={`Phạm vi cửa hàng: ${shop.name} · Phím tắt ⌘K / Ctrl+K`}
    >
      <div className="space-y-4">
        <Input
          ref={inputRef}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="Nhập mã đơn (DXR-...), tên sản phẩm, SKU, tên hoặc SĐT khách..."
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
                onClick={() => go(`/dashboard/${shop.slug}/orders?action=walkin`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <Plus className="w-4 h-4 text-primary" />
                  Tạo Đơn Thuê Tại Quầy (Walk-in)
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
                  Lịch Trống &amp; Lịch Thử Đồ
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
                  Danh sách Đơn Thuê &amp; Giao Trả
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/inventory`)}
                className="flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <Package className="w-4 h-4 text-primary" />
                  Sản Phẩm &amp; Tồn Kho Thuê/Bán
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
              <button
                type="button"
                onClick={() => go(`/dashboard/${shop.slug}/finance`)}
                className="sm:col-span-2 flex items-center justify-between p-3 rounded-lg border border-border-default bg-surface-subtle hover:bg-surface-hover text-left transition-colors cursor-pointer"
              >
                <span className="flex items-center gap-2.5 text-xs font-medium text-ink">
                  <Wallet className="w-4 h-4 text-primary" />
                  Tài Chính, Tiền Cọc &amp; Đối Soát
                </span>
                <ArrowRight className="w-3.5 h-3.5 text-ink-muted" />
              </button>
            </div>
          </div>
        ) : totalMatches === 0 ? (
          <div className="py-8 text-center text-xs text-ink-muted">
            Không tìm thấy đơn thuê, sản phẩm hoặc khách hàng khớp với{' '}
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

            {results.products.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Sản phẩm / Biến thể ({results.products.length})
                </span>
                {results.products.map((product) => (
                  <button
                    key={product.id}
                    type="button"
                    onClick={() =>
                      go(`/dashboard/${shop.slug}/inventory?search=${encodeURIComponent(product.title)}`)
                    }
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-medium text-ink truncate">
                          {product.title}
                        </span>
                      </div>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        {product.category} · {product.variants?.length || 0} biến thể
                      </span>
                    </div>
                    <Badge tone="success" size="sm">
                      {formatVnd(product.rentalPrice)}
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
