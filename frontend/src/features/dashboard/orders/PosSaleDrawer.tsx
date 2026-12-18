import React, { useEffect, useState } from 'react';
import { Check, Minus, Plus, ShoppingBag, Trash2 } from 'lucide-react';
import { catalogApi, type ProductDto } from '@/domains/catalog';
import { salesApi, type SaleOrderDto } from '@/domains/sales';
import { MoneySummaryList } from '@/shared/patterns';
import {
  Button,
  Drawer,
  FormField,
  Input,
  SegmentedControl,
  Select,
  Switch,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface PosSaleDrawerProps {
  shopId: string;
  shippingFee?: number;
  freeShippingThreshold?: number | null;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (order: SaleOrderDto) => void;
}

interface DraftLine {
  variantId: string;
  productTitle: string;
  variantLabel: string;
  unitSalePrice: number;
  quantity: number;
}

export const PosSaleDrawer: React.FC<PosSaleDrawerProps> = ({
  shopId,
  shippingFee: shopShippingFee = 0,
  freeShippingThreshold = null,
  isOpen,
  onClose,
  onCreated,
}) => {
  const { toast } = useToast();
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [selectedProductId, setSelectedProductId] = useState('');
  const [selectedVariantId, setSelectedVariantId] = useState('');
  const [lines, setLines] = useState<DraftLine[]>([]);

  const [customerName, setCustomerName] = useState('');
  const [customerPhone, setCustomerPhone] = useState('');
  const [paymentMethod, setPaymentMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [markCompleted, setMarkCompleted] = useState(true);
  const [customerNote, setCustomerNote] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [idempotencyKey, setIdempotencyKey] = useState(() => `pos-${Date.now()}`);

  useEffect(() => {
    setLines([]);
    setCustomerName('');
    setCustomerPhone('');
    setDeliveryAddress('');
    setCustomerNote('');
  }, [shopId]);

  useEffect(() => {
    if (!isOpen) {
      setLines([]);
      return;
    }
    setIdempotencyKey(`pos-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`);
    catalogApi
      .listProducts(shopId)
      .then((list) => {
        const saleable = list.filter((p) => p.supportsSale && p.variants.some((v) => (v.salePrice || 0) > 0));
        setProducts(saleable);
        if (saleable[0]) {
          setSelectedProductId(saleable[0].id);
          const v0 = saleable[0].variants.find((v) => (v.salePrice || 0) > 0);
          setSelectedVariantId(v0?.id || '');
        }
      })
      .catch(() => setProducts([]));
  }, [isOpen, shopId]);

  const activeProduct = products.find((p) => p.id === selectedProductId);
  const saleableVariants = (activeProduct?.variants || []).filter((v) => (v.salePrice || 0) > 0);

  const handleAddLine = () => {
    if (!activeProduct) return;
    const variant = saleableVariants.find((v) => v.id === selectedVariantId);
    if (!variant || !variant.salePrice) return;

    setLines((prev) => {
      const idx = prev.findIndex((l) => l.variantId === variant.id);
      if (idx >= 0) {
        return prev.map((l, i) => (i === idx ? { ...l, quantity: l.quantity + 1 } : l));
      }
      return [
        ...prev,
        {
          variantId: variant.id,
          productTitle: activeProduct.title,
          variantLabel: `Size ${variant.sizeLabel || 'Free'} · ${variant.colorLabel || 'Mặc định'}`,
          unitSalePrice: variant.salePrice || 0,
          quantity: 1,
        },
      ];
    });
  };

  const subtotal = lines.reduce((sum, l) => sum + l.unitSalePrice * l.quantity, 0);
  const computedShippingFee =
    pickupMethod === 'LOCAL_DELIVERY'
      ? freeShippingThreshold != null && subtotal >= freeShippingThreshold
        ? 0
        : shopShippingFee
      : 0;
  const grandTotal = subtotal + computedShippingFee;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!customerName.trim() || !customerPhone.trim()) {
      toast.warning('Vui lòng nhập tên và số điện thoại khách hàng');
      return;
    }
    if (lines.length === 0) {
      toast.warning('Vui lòng chọn ít nhất 1 sản phẩm bán');
      return;
    }
    if (pickupMethod === 'LOCAL_DELIVERY' && !deliveryAddress.trim()) {
      toast.warning('Vui lòng nhập địa chỉ giao hàng');
      return;
    }

    setIsSubmitting(true);
    try {
      const created = await salesApi.createPosSale(
        shopId,
        {
          customerName: customerName.trim(),
          customerPhone: customerPhone.trim(),
          pickupMethod,
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          paymentMethod,
          markCompleted,
          customerNote: customerNote.trim() || undefined,
          items: lines.map((l) => ({ variantId: l.variantId, quantity: l.quantity })),
        },
        idempotencyKey
      );
      toast.success(`Đã tạo đơn bán tại quầy ${created.publicCode}`);
      onCreated(created);
      setLines([]);
      setCustomerName('');
      setCustomerPhone('');
      setDeliveryAddress('');
      setCustomerNote('');
      onClose();
    } catch (err) {
      toast.error('Không thể tạo đơn bán POS', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      side="right"
      size="lg"
      mobileSheet
      title="Bán hàng tại quầy (POS)"
      description="Trừ trực tiếp tồn kho bán và ghi nhận doanh thu ngay."
    >
      <form onSubmit={handleSubmit} className="space-y-5">
        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
          <FormField label="Tên khách hàng" required>
            <Input
              required
              value={customerName}
              onChange={(e) => setCustomerName(e.target.value)}
              placeholder="Chị Lan / Khách lẻ"
            />
          </FormField>

          <FormField label="Số điện thoại" required>
            <Input
              required
              type="tel"
              value={customerPhone}
              onChange={(e) => setCustomerPhone(e.target.value)}
              placeholder="0909 123 456"
            />
          </FormField>
        </div>

        {/* Product / Variant Adder */}
        <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-3">
          <span className="text-xs font-semibold text-ink block">Chọn mẫu sản phẩm bán</span>
          <div className="grid grid-cols-1 sm:grid-cols-12 gap-2.5 items-end">
            <div className="sm:col-span-5">
              <FormField label="Sản phẩm">
                <Select
                  value={selectedProductId}
                  onChange={(e) => {
                    const pid = e.target.value;
                    setSelectedProductId(pid);
                    const p = products.find((x) => x.id === pid);
                    const v0 = p?.variants.find((v) => (v.salePrice || 0) > 0);
                    setSelectedVariantId(v0?.id || '');
                  }}
                >
                  {products.length === 0 ? (
                    <option value="">Chưa có sản phẩm mở bán</option>
                  ) : (
                    products.map((p) => (
                      <option key={p.id} value={p.id}>
                        {p.title}
                      </option>
                    ))
                  )}
                </Select>
              </FormField>
            </div>

            <div className="sm:col-span-5">
              <FormField label="Biến thể & Giá bán">
                <Select
                  value={selectedVariantId}
                  onChange={(e) => setSelectedVariantId(e.target.value)}
                >
                  {saleableVariants.map((v) => (
                    <option key={v.id} value={v.id}>
                      Size {v.sizeLabel || 'Free'} · {formatVnd(v.salePrice || 0)}
                    </option>
                  ))}
                </Select>
              </FormField>
            </div>

            <div className="sm:col-span-2">
              <Button
                type="button"
                variant="secondary"
                size="md"
                className="w-full"
                onClick={handleAddLine}
                disabled={!selectedVariantId}
                leftIcon={<Plus className="w-3.5 h-3.5" />}
              >
                Thêm
              </Button>
            </div>
          </div>

          {lines.length > 0 && (
            <ul className="divide-y divide-border-subtle pt-2">
              {lines.map((line) => (
                <li key={line.variantId} className="py-2 flex items-center justify-between gap-3 text-xs">
                  <div className="min-w-0">
                    <p className="font-medium text-ink truncate">{line.productTitle}</p>
                    <p className="text-[11px] text-ink-muted">
                      {line.variantLabel} · {formatVnd(line.unitSalePrice)}
                    </p>
                  </div>
                  <div className="flex items-center gap-2 shrink-0">
                    <button
                      type="button"
                      onClick={() =>
                        setLines((prev) =>
                          prev
                            .map((x) =>
                              x.variantId === line.variantId
                                ? { ...x, quantity: x.quantity - 1 }
                                : x
                            )
                            .filter((x) => x.quantity > 0)
                        )
                      }
                      className="w-6 h-6 rounded border border-border-default bg-surface flex items-center justify-center cursor-pointer"
                    >
                      <Minus className="w-3 h-3" />
                    </button>
                    <span className="font-mono font-semibold w-5 text-center tabular-nums">
                      {line.quantity}
                    </span>
                    <button
                      type="button"
                      onClick={() =>
                        setLines((prev) =>
                          prev.map((x) =>
                            x.variantId === line.variantId ? { ...x, quantity: x.quantity + 1 } : x
                          )
                        )
                      }
                      className="w-6 h-6 rounded border border-border-default bg-surface flex items-center justify-center cursor-pointer"
                    >
                      <Plus className="w-3 h-3" />
                    </button>
                    <button
                      type="button"
                      onClick={() =>
                        setLines((prev) => prev.filter((x) => x.variantId !== line.variantId))
                      }
                      className="p-1 text-ink-muted hover:text-status-danger cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
          <div className="space-y-1.5">
            <span className="text-xs font-medium text-ink block">Thanh toán tại quầy</span>
            <SegmentedControl
              fullWidth
              ariaLabel="Phương thức thanh toán"
              value={paymentMethod}
              onChange={(v) => setPaymentMethod(v as 'CASH' | 'BANK_TRANSFER')}
              options={[
                { value: 'CASH', label: 'Tiền mặt' },
                { value: 'BANK_TRANSFER', label: 'Chuyển khoản' },
              ]}
            />
          </div>

          <div className="space-y-1.5">
            <span className="text-xs font-medium text-ink block">Giao nhận</span>
            <SegmentedControl
              fullWidth
              ariaLabel="Hình thức nhận hàng"
              value={pickupMethod}
              onChange={(v) => {
                const next = v as 'IN_STORE' | 'LOCAL_DELIVERY';
                setPickupMethod(next);
                setMarkCompleted(next === 'IN_STORE');
              }}
              options={[
                { value: 'IN_STORE', label: 'Lấy ngay tại quầy' },
                { value: 'LOCAL_DELIVERY', label: 'Ship sau' },
              ]}
            />
          </div>
        </div>

        {pickupMethod === 'LOCAL_DELIVERY' && (
          <FormField label="Địa chỉ giao hàng" required>
            <Input
              required
              value={deliveryAddress}
              onChange={(e) => setDeliveryAddress(e.target.value)}
              placeholder="Địa chỉ nhận hàng..."
            />
          </FormField>
        )}

        <div className="flex items-center justify-between p-3 rounded-xl bg-surface-subtle border border-border-default">
          <div>
            <p className="text-xs font-semibold text-ink">Đánh dấu đã giao hàng ngay</p>
            <p className="text-[11px] text-ink-muted">Chốt thẳng sang trạng thái Hoàn tất (COMPLETED)</p>
          </div>
          <Switch checked={markCompleted} onChange={setMarkCompleted} />
        </div>

        <FormField label="Ghi chú đơn bán">
          <Textarea
            rows={2}
            value={customerNote}
            onChange={(e) => setCustomerNote(e.target.value)}
            placeholder="Ghi chú nội bộ nếu có..."
          />
        </FormField>

        <MoneySummaryList
          items={[
            ...(pickupMethod === 'LOCAL_DELIVERY'
              ? [
                  {
                    id: 'subtotal',
                    label: 'Tạm tính sản phẩm',
                    amount: subtotal,
                  },
                  {
                    id: 'shipping',
                    label:
                      computedShippingFee === 0 && freeShippingThreshold != null
                        ? 'Phí giao hàng (Miễn phí)'
                        : 'Phí giao hàng',
                    amount: computedShippingFee,
                  },
                ]
              : []),
            {
              id: 'total',
              label: 'Tổng tiền thu ngay',
              amount: grandTotal,
              tone: 'primary',
              isTotal: true,
            },
          ]}
        />

        <div className="flex justify-end gap-2.5 pt-2">
          <Button type="button" variant="outline" onClick={onClose}>
            Hủy
          </Button>
          <Button
            type="submit"
            variant="primary"
            isLoading={isSubmitting}
            leftIcon={markCompleted ? <Check className="w-4 h-4" /> : <ShoppingBag className="w-4 h-4" />}
          >
            Chốt Đơn Bán ({formatVnd(grandTotal)})
          </Button>
        </div>
      </form>
    </Drawer>
  );
};
