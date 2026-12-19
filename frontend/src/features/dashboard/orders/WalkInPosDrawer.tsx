import React, { useEffect, useMemo, useState } from 'react';
import { Plus, Trash2 } from 'lucide-react';
import { catalogApi, inventoryApi, type InventoryRowDto, type ProductDto } from '@/domains/catalog';
import {
  bookingApi,
  generateIdempotencyKey,
  type CustomerSummaryDto,
  type RentalOrderDto,
} from '@/domains/rental';
import {
  Button,
  Checkbox,
  Drawer,
  FormField,
  Input,
  MoneyInput,
  Select,
  Textarea,
  useToast,
} from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface WalkInPosDrawerProps {
  shopId: string;
  isOpen: boolean;
  onClose: () => void;
  onCreated: (order: RentalOrderDto) => void;
  prefillCustomer?: { name?: string; phone?: string; email?: string; variantId?: string; variantIds?: string[] };
}

interface DraftLine {
  variantId: string;
  quantity: number;
}

function defaultDateTimeLocal(offsetHours: number): string {
  const d = new Date(Date.now() + offsetHours * 3600 * 1000);
  d.setMinutes(0, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:00`;
}

export const WalkInPosDrawer: React.FC<WalkInPosDrawerProps> = ({
  shopId,
  isOpen,
  onClose,
  onCreated,
  prefillCustomer,
}) => {
  const { toast } = useToast();
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [inventoryRows, setInventoryRows] = useState<InventoryRowDto[]>([]);
  const [customerSuggestions, setCustomerSuggestions] = useState<CustomerSummaryDto[]>([]);

  const [customerName, setCustomerName] = useState('');
  const [customerPhone, setCustomerPhone] = useState('');
  const [customerEmail, setCustomerEmail] = useState('');
  const [pickupLocal, setPickupLocal] = useState(() => defaultDateTimeLocal(2));
  const [returnLocal, setReturnLocal] = useState(() => defaultDateTimeLocal(26));
  const [pickupMethod, setPickupMethod] = useState<'IN_STORE' | 'LOCAL_DELIVERY'>('IN_STORE');
  const [deliveryAddress, setDeliveryAddress] = useState('');
  const [deliveryFee, setDeliveryFee] = useState<number>(0);
  const [alterationNote, setAlterationNote] = useState('');
  const [advancePaidImmediately, setAdvancePaidImmediately] = useState(true);
  const [paymentMethod, setPaymentMethod] = useState<'CASH' | 'BANK_TRANSFER'>('CASH');
  const [lines, setLines] = useState<DraftLine[]>([]);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [idempotencyKey, setIdempotencyKey] = useState(() => generateIdempotencyKey('walkin'));

  const hasPrefillCustomer = Boolean(prefillCustomer?.name || prefillCustomer?.phone);

  useEffect(() => {
    if (!isOpen) {
      setCustomerName('');
      setCustomerPhone('');
      setCustomerEmail('');
      setDeliveryAddress('');
      setDeliveryFee(0);
      setAlterationNote('');
      setLines([]);
      setErrorMsg(null);
      return;
    }
    if (!shopId) return;
    setErrorMsg(null);
    setIdempotencyKey(generateIdempotencyKey('walkin'));
    if (prefillCustomer) {
      setCustomerName(prefillCustomer.name || '');
      setCustomerPhone(prefillCustomer.phone || '');
      setCustomerEmail(prefillCustomer.email || '');
    }
    Promise.all([
      catalogApi.listProducts(shopId),
      inventoryApi.getInventorySnapshot(shopId),
      hasPrefillCustomer ? Promise.resolve([]) : bookingApi.searchCustomers(shopId),
    ])
      .then(([prodList, invList, custList]) => {
        const rentalProds = prodList.filter((p) => p.supportsRental && p.variants.length > 0);
        setProducts(rentalProds);
        setInventoryRows(invList);
        setCustomerSuggestions(custList);
        if (rentalProds.length > 0) {
          const allVariantIds = new Set(rentalProds.flatMap((p) => p.variants.map((v) => v.id)));
          const prefillIds = (prefillCustomer?.variantIds || [])
            .filter((id) => allVariantIds.has(id));
          if (prefillIds.length > 0) {
            setLines((prev) =>
              prev.length > 0 ? prev : prefillIds.map((variantId) => ({ variantId, quantity: 1 }))
            );
          } else {
            const preferredVariantId =
              prefillCustomer?.variantId && allVariantIds.has(prefillCustomer.variantId)
                ? prefillCustomer.variantId
                : rentalProds[0].variants[0].id;
            setLines((prev) =>
              prev.length > 0 ? prev : [{ variantId: preferredVariantId, quantity: 1 }]
            );
          }
        }
      })
      .catch(() => {});
  }, [hasPrefillCustomer, isOpen, prefillCustomer, shopId]);

  const variantOptions = useMemo(() => {
    const invByVariant = new Map(inventoryRows.map((r) => [r.variantId, r]));
    return products.flatMap((p) =>
      p.variants.map((v) => {
        const inv = invByVariant.get(v.id);
        const usable = inv ? inv.rentalStock.usableQuantity : 0;
        return {
          value: v.id,
          label: `${p.title} — Size ${v.sizeLabel || 'Free'} (${v.colorLabel || 'Mặc định'}) · Khả dụng ${usable} · ${formatVnd(v.rentalBasePrice || 0)}/gói`,
        };
      })
    );
  }, [inventoryRows, products]);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!customerName.trim() || !customerPhone.trim()) {
      setErrorMsg('Vui lòng nhập tên và số điện thoại khách hàng.');
      return;
    }
    if (lines.length === 0) {
      setErrorMsg('Đơn thuê phải có ít nhất 1 sản phẩm.');
      return;
    }

    if (pickupMethod === 'LOCAL_DELIVERY' && !deliveryAddress.trim()) {
      setErrorMsg('Vui lòng nhập địa chỉ giao hàng.');
      return;
    }

    const pickupDate = new Date(pickupLocal);
    const returnDate = new Date(returnLocal);
    if (Number.isNaN(pickupDate.getTime()) || Number.isNaN(returnDate.getTime())) {
      setErrorMsg('Thời gian nhận hoặc trả đồ không hợp lệ.');
      return;
    }
    if (returnDate.getTime() <= pickupDate.getTime()) {
      setErrorMsg('Thời gian trả đồ phải sau thời gian nhận đồ.');
      return;
    }

    const pickupAt = pickupDate.toISOString();
    const returnDueAt = returnDate.toISOString();

    setIsSubmitting(true);
    try {
      const created = await bookingApi.createWalkInOrder(
        shopId,
        {
          customerName: customerName.trim(),
          customerPhone: customerPhone.trim(),
          customerEmail: customerEmail.trim() || undefined,
          pickupAt,
          returnDueAt,
          pickupMethod,
          returnMethod: 'IN_STORE',
          deliveryAddress: pickupMethod === 'LOCAL_DELIVERY' ? deliveryAddress.trim() : undefined,
          deliveryFee: pickupMethod === 'LOCAL_DELIVERY' ? deliveryFee : 0,
          alterationNote: alterationNote.trim() || undefined,
          advancePaidImmediately,
          paymentMethod,
          items: lines,
        },
        idempotencyKey
      );
      toast.success(`Đã tạo đơn Walk-in ${created.publicCode}`);
      onCreated(created);
      onClose();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể tạo đơn Walk-in.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      size="lg"
      mobileSheet
      title="Tạo đơn thuê tại quầy / Zalo (Walk-in)"
      description="Kiểm tra tồn thuê trống theo khoảng ngày và giữ lịch ngay."
      footer={
        <div className="flex items-center justify-end gap-2 w-full">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            type="submit"
            form="walkin-pos-form"
            variant="primary"
            size="sm"
            isLoading={isSubmitting}
          >
            Tạo đơn thuê
          </Button>
        </div>
      }
    >
      <form id="walkin-pos-form" onSubmit={handleSubmit} className="space-y-5">
        {!hasPrefillCustomer && customerSuggestions.length > 0 && (
          <div className="space-y-1.5">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-ink-muted block">
              Khách hàng gần đây
            </span>
            <div className="flex flex-wrap gap-1.5">
              {customerSuggestions.slice(0, 5).map((c) => (
                <button
                  key={c.id}
                  type="button"
                  onClick={() => {
                    setCustomerName(c.contactName);
                    setCustomerPhone(c.contactPhone || '');
                    setCustomerEmail(c.contactEmail || '');
                  }}
                  className="px-2.5 py-1 rounded-full text-xs border border-border-default bg-surface-subtle hover:bg-surface-hover text-ink cursor-pointer"
                >
                  {c.contactName} {c.contactPhone ? `· ${c.contactPhone}` : ''}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FormField label="Tên khách hàng" required>
            <Input
              id="walkin-name"
              value={customerName}
              onChange={(e) => setCustomerName(e.target.value)}
              placeholder="VD: Nguyễn Thị Mai"
              required
            />
          </FormField>
          <FormField label="Số điện thoại" required>
            <Input
              id="walkin-phone"
              type="tel"
              value={customerPhone}
              onChange={(e) => setCustomerPhone(e.target.value)}
              placeholder="0901 234 567"
              required
            />
          </FormField>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FormField label="Ngày & giờ nhận đồ" required>
            <Input
              id="walkin-pickup"
              type="datetime-local"
              value={pickupLocal}
              onChange={(e) => setPickupLocal(e.target.value)}
              required
            />
          </FormField>
          <FormField label="Ngày & giờ hẹn trả" required>
            <Input
              id="walkin-return"
              type="datetime-local"
              value={returnLocal}
              onChange={(e) => setReturnLocal(e.target.value)}
              required
            />
          </FormField>
        </div>

        {/* Product Lines */}
        <div className="space-y-2.5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Mẫu trang phục thuê
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              leftIcon={<Plus className="w-3.5 h-3.5" />}
              disabled={variantOptions.length === 0}
              onClick={() =>
                variantOptions[0] &&
                setLines((prev) => [...prev, { variantId: variantOptions[0].value, quantity: 1 }])
              }
            >
              Thêm mẫu
            </Button>
          </div>

          {variantOptions.length === 0 ? (
            <p className="text-xs text-ink-muted p-3 rounded-lg border border-dashed border-border-default">
              Chưa có sản phẩm cho thuê trong kho. Hãy tạo sản phẩm ở mục Sản phẩm & Tồn kho trước.
            </p>
          ) : (
            <div className="space-y-2">
              {lines.map((line, idx) => (
                <div key={idx} className="flex items-end gap-2">
                  <div className="flex-1 min-w-0">
                    <Select
                      aria-label={`Chọn mẫu thuê ${idx + 1}`}
                      value={line.variantId}
                      onChange={(e) =>
                        setLines((prev) =>
                          prev.map((item, i) =>
                            i === idx ? { ...item, variantId: e.target.value } : item
                          )
                        )
                      }
                      options={variantOptions}
                    />
                  </div>
                  <div className="w-20 shrink-0">
                    <Input
                      type="number"
                      min={1}
                      aria-label="Số lượng"
                      value={line.quantity}
                      onChange={(e) =>
                        setLines((prev) =>
                          prev.map((item, i) =>
                            i === idx
                              ? { ...item, quantity: Math.max(1, Number(e.target.value) || 1) }
                              : item
                          )
                        )
                      }
                    />
                  </div>
                  {lines.length > 1 && (
                    <Button
                      type="button"
                      variant="ghost"
                      size="iconSm"
                      aria-label="Xóa dòng"
                      onClick={() => setLines((prev) => prev.filter((_, i) => i !== idx))}
                    >
                      <Trash2 className="w-4 h-4 text-status-danger" />
                    </Button>
                  )}
                </div>
              ))}
            </div>
          )}
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <FormField label="Hình thức nhận đồ">
            <Select
              id="walkin-delivery"
              value={pickupMethod}
              onChange={(e) =>
                setPickupMethod(e.target.value as 'IN_STORE' | 'LOCAL_DELIVERY')
              }
              options={[
                { value: 'IN_STORE', label: 'Khách nhận trực tiếp tại tiệm' },
                { value: 'LOCAL_DELIVERY', label: 'Giao hàng nội thành' },
              ]}
            />
          </FormField>
          {pickupMethod === 'LOCAL_DELIVERY' && (
            <FormField label="Phí giao hàng">
              <MoneyInput
                id="walkin-ship-fee"
                value={deliveryFee}
                onChange={setDeliveryFee}
              />
            </FormField>
          )}
        </div>

        {pickupMethod === 'LOCAL_DELIVERY' && (
          <FormField label="Địa chỉ giao nhận">
            <Input
              id="walkin-addr"
              value={deliveryAddress}
              onChange={(e) => setDeliveryAddress(e.target.value)}
              placeholder="Số nhà, tên đường, quận/huyện..."
            />
          </FormField>
        )}

        <FormField label="Ghi chú số đo / chỉnh sửa (nếu có)">
          <Textarea
            id="walkin-alt"
            rows={2}
            value={alterationNote}
            onChange={(e) => setAlterationNote(e.target.value)}
            placeholder="VD: Lên lai 2cm, bóp eo nhẹ..."
          />
        </FormField>

        <div className="p-3.5 rounded-xl border border-border-default bg-surface-subtle/50 space-y-3">
          <Checkbox
            checked={advancePaidImmediately}
            onChange={(checked) => setAdvancePaidImmediately(checked)}
            label="Khách đã đóng cọc 30% tại quầy → Xác nhận CONFIRMED ngay"
          />
          {advancePaidImmediately && (
            <FormField label="Hình thức thu cọc">
              <Select
                id="walkin-pay-method"
                value={paymentMethod}
                onChange={(e) => setPaymentMethod(e.target.value as 'CASH' | 'BANK_TRANSFER')}
                options={[
                  { value: 'CASH', label: 'Tiền mặt tại quầy' },
                  { value: 'BANK_TRANSFER', label: 'Chuyển khoản ngân hàng' },
                ]}
              />
            </FormField>
          )}
        </div>

        {errorMsg && (
          <p role="alert" className="text-xs text-status-danger-text bg-status-danger-soft border border-status-danger-border rounded-lg p-3">
            {errorMsg}
          </p>
        )}
      </form>
    </Drawer>
  );
};
