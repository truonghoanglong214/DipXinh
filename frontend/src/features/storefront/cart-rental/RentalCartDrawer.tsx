import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Calendar, Minus, Plus, Shirt, Trash2 } from 'lucide-react';
import {
  RENTAL_CART_UPDATED_EVENT,
  rentalCartStore,
  type RentalCartState,
} from '@/domains/rental';
import { MoneySummaryList } from '@/shared/patterns';
import { Button, Drawer } from '@/shared/ui';
import { formatDateTimeVi, formatVnd } from '@/shared/utils';

export interface RentalCartDrawerProps {
  shopSlug: string;
  shopName: string;
  isOpen: boolean;
  onClose: () => void;
}

export const RentalCartDrawer: React.FC<RentalCartDrawerProps> = ({
  shopSlug,
  shopName,
  isOpen,
  onClose,
}) => {
  const navigate = useNavigate();
  const [cart, setCart] = useState<RentalCartState | null>(() =>
    rentalCartStore.getState(shopSlug)
  );

  useEffect(() => {
    setCart(rentalCartStore.getState(shopSlug));
    const handleSync = (e: Event) => {
      const detail = (e as CustomEvent<{ shopSlug?: string }>).detail;
      if (!detail?.shopSlug || detail.shopSlug === shopSlug) {
        setCart(rentalCartStore.getState(shopSlug));
      }
    };
    window.addEventListener(RENTAL_CART_UPDATED_EVENT, handleSync);
    return () => window.removeEventListener(RENTAL_CART_UPDATED_EVENT, handleSync);
  }, [shopSlug]);

  const items = cart?.items ?? [];
  const rentalTotal = items.reduce((sum, i) => sum + i.unitRentalAmount * i.quantity, 0);
  const depositTotal = items.reduce((sum, i) => sum + i.depositPerUnit * i.quantity, 0);
  const advance30 = Math.round(rentalTotal * 0.3);

  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      side="right"
      size="md"
      mobileSheet
      title="Giỏ thuê trang phục"
      description={`${shopName} · Gộp nhiều bộ trong cùng một lịch nhận/trả`}
    >
      {items.length === 0 || !cart ? (
        <div className="py-12 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-surface-subtle border border-border-default flex items-center justify-center mx-auto text-ink-muted">
            <Shirt className="w-5 h-5" />
          </div>
          <p className="text-sm font-semibold text-ink">Giỏ thuê đang trống</p>
          <p className="text-xs text-ink-muted max-w-xs mx-auto">
            Chọn ngày nhận/trả và bấm <strong>Thêm vào giỏ thuê</strong> tại trang chi tiết sản phẩm để thuê nhiều bộ cùng lúc.
          </p>
          <Button
            variant="outline"
            size="sm"
            onClick={() => {
              onClose();
              navigate(`/shop/${shopSlug}/products`);
            }}
          >
            Xem bộ sưu tập
          </Button>
        </div>
      ) : (
        <div className="flex flex-col h-full justify-between gap-5">
          <div className="space-y-4">
            <div className="p-3 rounded-xl bg-surface-subtle border border-border-default text-xs space-y-1">
              <div className="flex items-center gap-1.5 font-semibold text-ink">
                <Calendar className="w-3.5 h-3.5 text-primary" />
                <span>Lịch thuê chung</span>
              </div>
              <p className="text-ink-muted font-mono">
                Nhận: <strong className="text-ink">{formatDateTimeVi(cart.pickupAt)}</strong>
              </p>
              <p className="text-ink-muted font-mono">
                Trả: <strong className="text-ink">{formatDateTimeVi(cart.returnDueAt)}</strong>
              </p>
            </div>

            <ul className="divide-y divide-border-subtle">
              {items.map((item) => (
                <li key={item.variantId} className="py-3 flex items-start gap-3">
                  {item.imageUrl ? (
                    <img
                      src={item.imageUrl}
                      alt={item.productTitle}
                      width={56}
                      height={72}
                      className="w-14 h-18 rounded-lg object-cover border border-border-default shrink-0"
                    />
                  ) : (
                    <div className="w-14 h-18 rounded-lg bg-surface-subtle border border-border-default shrink-0" />
                  )}
                  <div className="flex-1 min-w-0">
                    <p className="text-xs font-semibold text-ink truncate">{item.productTitle}</p>
                    <p className="text-[11px] text-ink-muted mt-0.5">{item.variantLabel}</p>
                    <p className="text-xs font-mono font-semibold text-primary mt-1">
                      {formatVnd(item.unitRentalAmount)} / {item.rentalDays} ngày
                    </p>
                    <div className="flex items-center gap-1.5 mt-2">
                      <button
                        type="button"
                        aria-label="Giảm số lượng thuê"
                        onClick={() =>
                          rentalCartStore.updateQuantity(shopSlug, item.variantId, item.quantity - 1)
                        }
                        className="w-6 h-6 rounded border border-border-default flex items-center justify-center cursor-pointer hover:bg-surface-subtle"
                      >
                        <Minus className="w-3 h-3" />
                      </button>
                      <span className="w-6 text-center text-xs font-mono font-semibold">
                        {item.quantity}
                      </span>
                      <button
                        type="button"
                        aria-label="Tăng số lượng thuê"
                        onClick={() =>
                          rentalCartStore.updateQuantity(shopSlug, item.variantId, item.quantity + 1)
                        }
                        className="w-6 h-6 rounded border border-border-default flex items-center justify-center cursor-pointer hover:bg-surface-subtle"
                      >
                        <Plus className="w-3 h-3" />
                      </button>
                    </div>
                  </div>
                  <button
                    type="button"
                    aria-label="Xóa khỏi giỏ thuê"
                    onClick={() => rentalCartStore.removeItem(shopSlug, item.variantId)}
                    className="p-1.5 text-ink-muted hover:text-status-danger-text cursor-pointer"
                  >
                    <Trash2 className="w-4 h-4" />
                  </button>
                </li>
              ))}
            </ul>
          </div>

          <div className="space-y-3 pt-4 border-t border-border-default">
            <MoneySummaryList
              items={[
                { id: 'rental', label: 'Tổng tiền thuê tạm tính', amount: rentalTotal },
                {
                  id: 'advance',
                  label: 'Cọc giữ chỗ 30%',
                  amount: advance30,
                  tone: 'primary',
                  isTotal: true,
                },
                {
                  id: 'deposit',
                  label: 'Cọc thế chân (thu khi nhận đồ)',
                  amount: depositTotal,
                  tone: 'muted',
                },
              ]}
            />
            <Button
              variant="primary"
              size="lg"
              className="w-full"
              onClick={() => {
                onClose();
                navigate(`/shop/${shopSlug}/checkout/rent?source=cart`);
              }}
            >
              Đặt thuê {items.reduce((s, i) => s + i.quantity, 0)} bộ
            </Button>
          </div>
        </div>
      )}
    </Drawer>
  );
};
