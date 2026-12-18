import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowRight, Minus, Plus, ShoppingBag, Trash2 } from 'lucide-react';
import {
  SALE_CART_UPDATED_EVENT,
  saleCartStore,
  type SaleCartItem,
} from '@/domains/sales';
import { Button, Drawer } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface SaleCartDrawerProps {
  shopSlug: string;
  shopName: string;
  freeShippingThreshold?: number | null;
  isOpen: boolean;
  onClose: () => void;
}

export const SaleCartDrawer: React.FC<SaleCartDrawerProps> = ({
  shopSlug,
  shopName,
  freeShippingThreshold = null,
  isOpen,
  onClose,
}) => {
  const navigate = useNavigate();
  const [items, setItems] = useState<SaleCartItem[]>(() => saleCartStore.getItems(shopSlug));

  useEffect(() => {
    setItems(saleCartStore.getItems(shopSlug));
    const handleSync = (e: Event) => {
      const detail = (e as CustomEvent<{ shopSlug?: string }>).detail;
      if (!detail?.shopSlug || detail.shopSlug === shopSlug) {
        setItems(saleCartStore.getItems(shopSlug));
      }
    };
    window.addEventListener(SALE_CART_UPDATED_EVENT, handleSync);
    return () => window.removeEventListener(SALE_CART_UPDATED_EVENT, handleSync);
  }, [shopSlug]);

  const subtotal = items.reduce((sum, i) => sum + i.unitSalePrice * i.quantity, 0);
  const remainingForFreeShip =
    freeShippingThreshold != null ? Math.max(0, freeShippingThreshold - subtotal) : 0;

  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      side="right"
      size="md"
      mobileSheet
      title="Giỏ mua hàng"
      description={`${shopName} · Giỏ hàng tách biệt theo cửa hàng`}
    >
      {items.length === 0 ? (
        <div className="py-12 text-center space-y-3">
          <div className="w-12 h-12 rounded-2xl bg-surface-subtle border border-border-default flex items-center justify-center mx-auto text-ink-muted">
            <ShoppingBag className="w-5 h-5" />
          </div>
          <p className="text-sm font-semibold text-ink">Giỏ mua hàng đang trống</p>
          <p className="text-xs text-ink-muted max-w-xs mx-auto">
            Chọn chế độ <strong>Mua sở hữu</strong> tại trang sản phẩm để thêm trang phục vào giỏ.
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
            {freeShippingThreshold != null && (
              <div className="p-3 rounded-xl bg-surface-subtle border border-border-default text-xs">
                {remainingForFreeShip > 0 ? (
                  <p className="text-ink-muted">
                    Mua thêm{' '}
                    <strong className="font-mono text-primary">
                      {formatVnd(remainingForFreeShip)}
                    </strong>{' '}
                    để được <strong>miễn phí giao hàng</strong>.
                  </p>
                ) : (
                  <p className="font-semibold text-status-success-text">
                    Đơn hàng đủ điều kiện miễn phí giao hàng!
                  </p>
                )}
              </div>
            )}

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
                    <div className="w-14 h-18 rounded-lg bg-surface-subtle border border-border-default flex items-center justify-center shrink-0 text-ink-subtle">
                      <ShoppingBag className="w-4 h-4" />
                    </div>
                  )}

                  <div className="flex-1 min-w-0 space-y-1">
                    <p className="text-xs font-semibold text-ink truncate">{item.productTitle}</p>
                    <p className="text-[11px] text-ink-muted">
                      Size {item.sizeLabel || 'Free'} · {item.colorLabel || 'Mặc định'}
                    </p>
                    <p className="text-xs font-mono font-semibold text-primary tabular-nums">
                      {formatVnd(item.unitSalePrice)}
                    </p>

                    <div className="flex items-center justify-between pt-1">
                      <div className="inline-flex items-center gap-1.5">
                        <button
                          type="button"
                          aria-label={`Giảm số lượng ${item.productTitle}`}
                          onClick={() =>
                            saleCartStore.updateQuantity(shopSlug, item.variantId, item.quantity - 1)
                          }
                          className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center hover:bg-surface-subtle cursor-pointer"
                        >
                          <Minus className="w-3 h-3" />
                        </button>
                        <span className="w-6 text-center font-mono text-xs font-semibold tabular-nums">
                          {item.quantity}
                        </span>
                        <button
                          type="button"
                          aria-label={`Tăng số lượng ${item.productTitle}`}
                          onClick={() =>
                            saleCartStore.updateQuantity(shopSlug, item.variantId, item.quantity + 1)
                          }
                          className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center hover:bg-surface-subtle cursor-pointer"
                        >
                          <Plus className="w-3 h-3" />
                        </button>
                      </div>

                      <button
                        type="button"
                        aria-label={`Xóa ${item.productTitle}`}
                        onClick={() => saleCartStore.removeItem(shopSlug, item.variantId)}
                        className="p-1.5 rounded-md text-ink-muted hover:text-status-danger hover:bg-status-danger-soft cursor-pointer"
                      >
                        <Trash2 className="w-3.5 h-3.5" />
                      </button>
                    </div>
                  </div>
                </li>
              ))}
            </ul>
          </div>

          <div className="pt-4 border-t border-border-default space-y-3">
            <div className="flex items-center justify-between text-sm">
              <span className="text-ink-muted">Tạm tính</span>
              <strong className="font-mono text-base font-bold text-ink tabular-nums">
                {formatVnd(subtotal)}
              </strong>
            </div>

            <Button
              variant="primary"
              size="lg"
              className="w-full"
              rightIcon={<ArrowRight className="w-4 h-4" />}
              onClick={() => {
                onClose();
                navigate(`/shop/${shopSlug}/checkout/buy`);
              }}
            >
              Tiến hành đặt mua
            </Button>
          </div>
        </div>
      )}
    </Drawer>
  );
};
