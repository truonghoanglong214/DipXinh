import React, { useEffect, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowRight,
  CalendarClock,
  ClipboardList,
  Loader2,
  Package,
  Plus,
  Search,
  User,
  Wallet,
} from 'lucide-react';
import type { DomainRole } from '@/domains/auth';
import { bookingApi, type CustomerSummaryDto, type RentalOrderDto } from '@/domains/rental';
import { salesApi, type SaleOrderDto } from '@/domains/sales';
import type { Shop } from '@/domains/tenant';
import { Badge, Dialog, Input } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface QuickLookupDialogProps {
  isOpen: boolean;
  onClose: () => void;
  shop: Shop;
  currentRole?: DomainRole;
}

/**
 * Global Command Quick Lookup (`Cmd+K` / `Ctrl+K`) inside Shop Dashboard.
 * Searches across active shop's Rental Orders, Sale Orders and Customer Profiles via live backend API.
 */
export const QuickLookupDialog: React.FC<QuickLookupDialogProps> = ({
  isOpen,
  onClose,
  shop,
  currentRole,
}) => {
  const navigate = useNavigate();
  const [query, setQuery] = useState('');
  const [isSearching, setIsSearching] = useState(false);
  const [orders, setOrders] = useState<RentalOrderDto[]>([]);
  const [saleOrders, setSaleOrders] = useState<SaleOrderDto[]>([]);
  const [customers, setCustomers] = useState<CustomerSummaryDto[]>([]);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!isOpen) {
      setQuery('');
      setOrders([]);
      setSaleOrders([]);
      setCustomers([]);
      setIsSearching(false);
    }
  }, [isOpen]);

  const normalizedQuery = query.trim();

  useEffect(() => {
    if (!isOpen || !normalizedQuery) {
      setOrders([]);
      setSaleOrders([]);
      setCustomers([]);
      setIsSearching(false);
      return;
    }

    let active = true;
    setIsSearching(true);
    const timer = window.setTimeout(async () => {
      try {
        const [ordersRes, salesRes, customersRes] = await Promise.allSettled([
          bookingApi.listOrders(shop.id, { search: normalizedQuery }),
          salesApi.listShopOrders(shop.id, { q: normalizedQuery }),
          bookingApi.searchCustomers(shop.id, normalizedQuery),
        ]);
        if (!active) return;
        setOrders(ordersRes.status === 'fulfilled' ? ordersRes.value.slice(0, 5) : []);
        setSaleOrders(salesRes.status === 'fulfilled' ? salesRes.value.slice(0, 5) : []);
        setCustomers(customersRes.status === 'fulfilled' ? customersRes.value.slice(0, 4) : []);
      } finally {
        if (active) setIsSearching(false);
      }
    }, 300);

    return () => {
      active = false;
      window.clearTimeout(timer);
    };
  }, [isOpen, normalizedQuery, shop.id]);

  const totalMatches = orders.length + saleOrders.length + customers.length;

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
          placeholder="Nhập mã đơn (DXR-..., DXS-...), tên sản phẩm, SKU, tên hoặc SĐT khách..."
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
              {currentRole !== 'SHOP_STAFF' && (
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
              )}
            </div>
          </div>
        ) : isSearching ? (
          <div className="py-8 flex items-center justify-center gap-2 text-xs text-ink-muted">
            <Loader2 className="w-4 h-4 animate-spin text-primary" />
            <span>Đang tìm kiếm...</span>
          </div>
        ) : totalMatches === 0 ? (
          <div className="py-8 text-center text-xs text-ink-muted">
            Không tìm thấy đơn thuê hoặc khách hàng khớp với{' '}
            <strong className="text-ink">&ldquo;{query}&rdquo;</strong>.
          </div>
        ) : (
          <div className="space-y-4 max-h-80 overflow-y-auto pr-1">
            {orders.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Đơn thuê ({orders.length})
                </span>
                {orders.map((order) => (
                  <button
                    key={order.id}
                    type="button"
                    onClick={() => go(`/dashboard/${shop.slug}/orders?orderId=${order.id}`)}
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-primary">
                          {order.publicCode}
                        </span>
                        <span className="text-xs font-medium text-ink truncate">
                          {order.customer?.contactName || 'Khách lẻ'}
                        </span>
                      </div>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        {order.customer?.contactPhone || '—'} · {formatVnd(order.rentalAmount)}
                      </span>
                    </div>
                    <Badge tone="neutral" size="sm">
                      {order.status}
                    </Badge>
                  </button>
                ))}
              </div>
            )}

            {saleOrders.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Đơn mua hàng ({saleOrders.length})
                </span>
                {saleOrders.map((so) => (
                  <button
                    key={so.id}
                    type="button"
                    onClick={() => go(`/dashboard/${shop.slug}/orders?tab=sales&orderId=${so.id}`)}
                    className="w-full flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-border-subtle hover:bg-surface-subtle text-left transition-colors cursor-pointer"
                  >
                    <div className="min-w-0">
                      <div className="flex items-center gap-2">
                        <span className="font-mono text-xs font-semibold text-primary">
                          {so.publicCode}
                        </span>
                        <span className="text-xs font-medium text-ink truncate">
                          {so.customer?.name || 'Khách lẻ'}
                        </span>
                      </div>
                      <span className="text-[11px] text-ink-muted block mt-0.5">
                        {so.customer?.phone || '—'} · {formatVnd(so.totalAmount)}
                      </span>
                    </div>
                    <Badge tone="neutral" size="sm">
                      {so.status}
                    </Badge>
                  </button>
                ))}
              </div>
            )}

            {customers.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
                  Khách hàng ({customers.length})
                </span>
                {customers.map((customer) => (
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
                          {customer.contactName}
                        </span>
                        <span className="text-[11px] text-ink-muted font-mono">
                          {customer.contactPhone || '—'}
                        </span>
                      </div>
                    </div>
                    <span className="text-[11px] text-ink-muted shrink-0">
                      Xem hồ sơ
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
