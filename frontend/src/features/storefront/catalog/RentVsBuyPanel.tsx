import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { Calendar, CheckCircle2, Minus, Plus, ShoppingBag, XCircle } from 'lucide-react';
import {
  catalogApi,
  type ProductDto,
  type ProductRentalAvailabilityDto,
  type ProductRentalCalendarDto,
  type ProductSaleAvailabilityDto,
} from '@/domains/catalog';
import { rentalCartStore } from '@/domains/rental';
import { saleCartStore } from '@/domains/sales';
import { MoneySummaryList, type MoneySummaryItem } from '@/shared/patterns';
import { Button, FormField, Input, SegmentedControl, useToast } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export const RENT_DRAFT_STORAGE_KEY = 'dx_rent_checkout_draft';

export interface RentCheckoutDraft {
  shopSlug: string;
  productId: string;
  productTitle: string;
  imageUrl?: string;
  variantId: string;
  variantLabel: string;
  quantity: number;
  pickupAt: string;
  returnDueAt: string;
  rentalDays: number;
  unitRentalAmount: number;
  depositPerUnit: number;
}

export interface RentVsBuyPanelProps {
  shopSlug: string;
  product: ProductDto;
}

function defaultDateTimeLocal(offsetDays: number, hour: number): string {
  const d = new Date(Date.now() + offsetDays * 24 * 3600 * 1000);
  d.setHours(hour, 0, 0, 0);
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:00`;
}

export const RentVsBuyPanel: React.FC<RentVsBuyPanelProps> = ({ shopSlug, product }) => {
  const navigate = useNavigate();
  const { toast } = useToast();

  const initialMode = product.supportsRental ? 'RENT' : 'SALE';
  const [mode, setMode] = useState<'RENT' | 'SALE'>(initialMode);
  const [selectedVariantId, setSelectedVariantId] = useState<string>(
    () => product.variants[0]?.id || ''
  );

  const [pickupLocal, setPickupLocal] = useState(() => defaultDateTimeLocal(1, 9));
  const [returnLocal, setReturnLocal] = useState(() => defaultDateTimeLocal(3, 9));
  const [quantity, setQuantity] = useState(1);

  const [availability, setAvailability] = useState<ProductRentalAvailabilityDto | null>(null);
  const [calendarData, setCalendarData] = useState<ProductRentalCalendarDto | null>(null);
  const [saleAvailability, setSaleAvailability] = useState<ProductSaleAvailabilityDto | null>(null);
  const [isLoadingSaleStock, setIsLoadingSaleStock] = useState(false);
  const [isChecking, setIsChecking] = useState(false);
  const [availError, setAvailError] = useState<string | null>(null);
  const [rentalCartFeedback, setRentalCartFeedback] = useState<{
    type: 'added' | 'mismatch';
    message: string;
  } | null>(null);

  useEffect(() => {
    setSelectedVariantId(product.variants[0]?.id || '');
    setMode(product.supportsRental ? 'RENT' : 'SALE');
    setRentalCartFeedback(null);
  }, [product]);

  useEffect(() => {
    if (!product.supportsSale) {
      setSaleAvailability(null);
      return;
    }
    const controller = new AbortController();
    setIsLoadingSaleStock(true);
    catalogApi
      .getStorefrontSaleAvailability(shopSlug, product.id, controller.signal)
      .then((res) => setSaleAvailability(res))
      .catch(() => setSaleAvailability(null))
      .finally(() => setIsLoadingSaleStock(false));
    return () => controller.abort();
  }, [product.id, product.supportsSale, shopSlug]);

  useEffect(() => {
    if (!product.supportsRental) return;
    const controller = new AbortController();
    catalogApi
      .getRentalCalendar(shopSlug, product.id, undefined, controller.signal)
      .then((res) => setCalendarData(res))
      .catch(() => {});
    return () => controller.abort();
  }, [product.id, product.supportsRental, shopSlug]);

  useEffect(() => {
    if (mode !== 'RENT' || !product.supportsRental) return;
    const pickupDate = new Date(pickupLocal);
    const returnDate = new Date(returnLocal);
    if (
      Number.isNaN(pickupDate.getTime()) ||
      Number.isNaN(returnDate.getTime()) ||
      pickupDate >= returnDate
    ) {
      setAvailError('Thời gian nhận đồ phải trước thời gian trả đồ.');
      setAvailability(null);
      return;
    }
    if (pickupDate.getTime() < Date.now() - 5 * 60 * 1000) {
      setAvailError('Thời gian nhận đồ không được ở trong quá khứ.');
      setAvailability(null);
      return;
    }

    setAvailError(null);
    const controller = new AbortController();
    setIsChecking(true);

    catalogApi
      .getStorefrontRentalAvailability(
        shopSlug,
        product.id,
        {
          pickupAt: pickupDate.toISOString(),
          returnDueAt: returnDate.toISOString(),
        },
        controller.signal
      )
      .then((res) => {
        setAvailability(res);
        const curr = res.variants.find((v) => v.variantId === selectedVariantId);
        if (curr && quantity > Math.max(1, curr.availableQuantity)) {
          setQuantity(Math.max(1, curr.availableQuantity));
        }
      })
      .catch((err) => {
        if (err instanceof DOMException && err.name === 'AbortError') return;
        setAvailError(err instanceof Error ? err.message : 'Không thể kiểm tra lịch trống.');
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setIsChecking(false);
        }
      });

    return () => controller.abort();
  }, [mode, pickupLocal, product.id, product.supportsRental, returnLocal, shopSlug]);

  const selectedVariant = useMemo(
    () => product.variants.find((v) => v.id === selectedVariantId) || product.variants[0],
    [product.variants, selectedVariantId]
  );

  const selectedAvail = useMemo(
    () => availability?.variants.find((v) => v.variantId === selectedVariant?.id),
    [availability, selectedVariant]
  );

  const availableQty = selectedAvail?.availableQuantity ?? 0;
  const unitRentalAmount = selectedAvail?.rentalAmount ?? selectedVariant?.rentalBasePrice ?? 0;
  const depositPerUnit =
    selectedAvail?.securityDepositAmount ?? selectedVariant?.securityDepositAmount ?? 0;
  const totalRental = unitRentalAmount * quantity;
  const totalAdvance = Math.round(totalRental * 0.3);
  const totalDeposit = depositPerUnit * quantity;

  const rentSummaryItems: MoneySummaryItem[] = [
    {
      id: 'rental',
      label: `Tiền thuê (${availability?.rentalDays ?? 1} ngày × ${quantity} bộ)`,
      amount: totalRental,
      tone: 'primary',
    },
    {
      id: 'advance',
      label: 'Cọc đặt trước 30% giữ chỗ',
      amount: totalAdvance,
      tone: 'default',
    },
    {
      id: 'deposit',
      label: 'Tiền cọc thế chân khi nhận đồ (hoàn lại)',
      amount: totalDeposit,
      tone: 'muted',
      isDividerBefore: true,
    },
  ];

  const selectedSaleVariant = saleAvailability?.variants.find(
    (v) => v.variantId === selectedVariantId
  );
  const saleAvailableQty = selectedSaleVariant?.availableQuantity ?? null;
  const isSaleOutOfStock = saleAvailableQty !== null && saleAvailableQty <= 0;

  const handleProceedRent = () => {
    if (!selectedVariant || availableQty < quantity) return;
    const draft: RentCheckoutDraft = {
      shopSlug,
      productId: product.id,
      productTitle: product.title,
      imageUrl: product.images[0],
      variantId: selectedVariant.id,
      variantLabel: `Size ${selectedVariant.sizeLabel || 'Free'} · ${selectedVariant.colorLabel || 'Mặc định'}`,
      quantity,
      pickupAt: new Date(pickupLocal).toISOString(),
      returnDueAt: new Date(returnLocal).toISOString(),
      rentalDays: availability?.rentalDays ?? 1,
      unitRentalAmount,
      depositPerUnit,
    };
    try {
      window.sessionStorage.setItem(RENT_DRAFT_STORAGE_KEY, JSON.stringify(draft));
    } catch {
      // ignore
    }
    navigate(`/shop/${shopSlug}/checkout/rent`);
  };

  const handleAddToRentalCart = (replaceOnDateMismatch = false) => {
    if (!selectedVariant || availableQty < quantity) return;
    const result = rentalCartStore.addItem(
      shopSlug,
      {
        variantId: selectedVariant.id,
        productId: product.id,
        productTitle: product.title,
        variantLabel: `Size ${selectedVariant.sizeLabel || 'Free'} · ${selectedVariant.colorLabel || 'Mặc định'}`,
        imageUrl: product.images[0],
        quantity,
        pickupAt: new Date(pickupLocal).toISOString(),
        returnDueAt: new Date(returnLocal).toISOString(),
        rentalDays: availability?.rentalDays ?? 1,
        unitRentalAmount,
        depositPerUnit,
      },
      { replaceOnDateMismatch }
    );
    if (result.dateMismatch) {
      setRentalCartFeedback({
        type: 'mismatch',
        message:
          'Giỏ thuê hiện tại đang chọn khung ngày khác. Bạn muốn thay giỏ bằng ngày mới này?',
      });
      return;
    }
    setRentalCartFeedback({
      type: 'added',
      message: `Đã thêm ${quantity} bộ vào giỏ thuê.`,
    });
  };

  return (
    <div className="rounded-2xl border border-border-default bg-surface p-5 sm:p-6 space-y-5 shadow-card">
      {product.supportsRental && product.supportsSale && (
        <SegmentedControl
          fullWidth
          ariaLabel="Chọn hình thức thuê hoặc mua"
          value={mode}
          onChange={(v) => setMode(v as 'RENT' | 'SALE')}
          options={[
            { value: 'RENT', label: 'Thuê theo ngày' },
            { value: 'SALE', label: 'Mua sở hữu' },
          ]}
        />
      )}

      {/* Variant Picker */}
      <div className="space-y-2">
        <span className="text-xs font-semibold uppercase tracking-wider text-ink-muted block">
          Chọn Size & Màu sắc
        </span>
        <div className="flex flex-wrap gap-2">
          {product.variants.map((v) => {
            const isSelected = v.id === selectedVariant?.id;
            const availForVariant = availability?.variants.find((av) => av.variantId === v.id);
            return (
              <button
                key={v.id}
                type="button"
                onClick={() => {
                  setSelectedVariantId(v.id);
                  setQuantity(1);
                }}
                className={`px-3 py-2 rounded-lg border text-xs font-medium transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary bg-primary-soft text-primary font-semibold'
                    : 'border-border-default bg-surface hover:bg-surface-subtle text-ink'
                }`}
              >
                <span>
                  Size {v.sizeLabel || 'Free'} · {v.colorLabel || 'Mặc định'}
                </span>
                {mode === 'RENT' && availForVariant && (
                  <span className="ml-1.5 font-mono text-[10px] opacity-80">
                    ({availForVariant.availableQuantity} trống)
                  </span>
                )}
              </button>
            );
          })}
        </div>
      </div>

      {mode === 'RENT' && product.supportsRental ? (
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <FormField label="Ngày & giờ nhận đồ" required>
              <Input
                type="datetime-local"
                value={pickupLocal}
                onChange={(e) => setPickupLocal(e.target.value)}
              />
            </FormField>
            <FormField label="Ngày & giờ trả đồ" required>
              <Input
                type="datetime-local"
                value={returnLocal}
                onChange={(e) => setReturnLocal(e.target.value)}
              />
            </FormField>
          </div>

          {(() => {
            const varCal = calendarData?.variants.find((v) => v.variantId === selectedVariantId);
            if (!varCal || varCal.days.length === 0) return null;
            return (
              <div className="space-y-1.5">
                <span className="text-[11px] font-medium text-ink-muted block">
                  Lịch trống 14 ngày tới (Size {selectedVariant?.sizeLabel || 'Free'}):
                </span>
                <div className="grid grid-cols-7 gap-1">
                  {varCal.days.map((d) => {
                    const [, mm, dd] = d.date.split('-');
                    const isAvail = d.availableQuantity > 0;
                    return (
                      <div
                        key={d.date}
                        title={`${dd}/${mm}: còn ${d.availableQuantity}/${varCal.usableQuantity} chiếc`}
                        className={`py-1 px-0.5 rounded-md border text-center text-[10px] font-mono ${
                          isAvail
                            ? 'bg-status-success-soft/60 text-status-success-text border-status-success-border'
                            : 'bg-status-danger-soft/60 text-status-danger-text border-status-danger-border line-through'
                        }`}
                      >
                        <div>{dd}/{mm}</div>
                        <div className="text-[9px] opacity-80">{d.availableQuantity}</div>
                      </div>
                    );
                  })}
                </div>
              </div>
            );
          })()}

          {availError ? (
            <div className="p-3 rounded-lg bg-status-danger-soft border border-status-danger-border text-xs text-status-danger-text">
              {availError}
            </div>
          ) : (
            <div className="flex items-center justify-between gap-2 p-3 rounded-xl bg-surface-subtle border border-border-default">
              {isChecking ? (
                <span className="text-xs text-ink-muted">Đang kiểm tra lịch trống...</span>
              ) : availableQty > 0 ? (
                <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-status-success-text">
                  <CheckCircle2 className="w-4 h-4 text-status-success" />
                  Còn {availableQty} chiếc trống trong khoảng ngày này
                </span>
              ) : (
                <span className="inline-flex items-center gap-1.5 text-xs font-semibold text-status-danger-text">
                  <XCircle className="w-4 h-4 text-status-danger" />
                  Hết mẫu trong khoảng ngày này — hãy đổi ngày hoặc chọn size khác
                </span>
              )}

              {availableQty > 0 && (
                <div className="flex items-center gap-1.5">
                  <button
                    type="button"
                    aria-label="Giảm số lượng"
                    disabled={quantity <= 1}
                    onClick={() => setQuantity((q) => Math.max(1, q - 1))}
                    className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center disabled:opacity-40 cursor-pointer"
                  >
                    <Minus className="w-3.5 h-3.5" />
                  </button>
                  <span className="w-6 text-center font-mono text-xs font-semibold">
                    {quantity}
                  </span>
                  <button
                    type="button"
                    aria-label="Tăng số lượng"
                    disabled={quantity >= availableQty}
                    onClick={() => setQuantity((q) => Math.min(availableQty, q + 1))}
                    className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center disabled:opacity-40 cursor-pointer"
                  >
                    <Plus className="w-3.5 h-3.5" />
                  </button>
                </div>
              )}
            </div>
          )}

          <MoneySummaryList title="Báo giá thuê dự kiến" items={rentSummaryItems} />

          <div className="space-y-2.5 pt-1">
            <Button
              variant="primary"
              size="lg"
              className="w-full"
              disabled={isChecking || Boolean(availError) || availableQty < quantity}
              leftIcon={<ShoppingBag className="w-4 h-4" />}
              onClick={handleProceedRent}
            >
              Đặt Thuê Ngay — Cọc giữ chỗ {formatVnd(totalAdvance)}
            </Button>
            <Button
              variant="secondary"
              size="md"
              className="w-full"
              disabled={isChecking || Boolean(availError) || availableQty < quantity}
              leftIcon={<ShoppingBag className="w-4 h-4" />}
              onClick={() => handleAddToRentalCart(false)}
            >
              Thêm vào giỏ thuê
            </Button>
            {rentalCartFeedback?.type === 'added' && (
              <p className="text-xs font-medium text-emerald-700 bg-emerald-50 border border-emerald-200 rounded-lg px-3 py-2">
                {rentalCartFeedback.message}
              </p>
            )}
            {rentalCartFeedback?.type === 'mismatch' && (
              <div className="p-3 rounded-lg bg-amber-50 border border-amber-200 space-y-2">
                <p className="text-xs text-amber-900">{rentalCartFeedback.message}</p>
                <div className="flex gap-2">
                  <Button
                    variant="primary"
                    size="sm"
                    onClick={() => handleAddToRentalCart(true)}
                  >
                    Thay bằng ngày mới
                  </Button>
                  <Button
                    variant="ghost"
                    size="sm"
                    onClick={() => setRentalCartFeedback(null)}
                  >
                    Giữ giỏ cũ
                  </Button>
                </div>
              </div>
            )}

            <Button
              variant="outline"
              size="md"
              className="w-full"
              leftIcon={<Calendar className="w-4 h-4" />}
              onClick={() =>
                navigate(`/shop/${shopSlug}/fitting?variantId=${selectedVariant?.id || ''}`)
              }
            >
              Hẹn Giờ Thử Mẫu Này Tại Tiệm
            </Button>
          </div>
        </div>
      ) : (
        <div className="space-y-4">
          <div className="p-4 rounded-xl bg-surface-subtle border border-border-default space-y-1">
            <span className="text-xs text-ink-muted block">Giá bán sở hữu</span>
            <div className="flex items-baseline gap-2.5 font-mono tabular-nums">
              <strong className="text-2xl font-bold text-primary">
                {formatVnd(selectedVariant?.salePrice || 0)}
              </strong>
              {selectedVariant?.compareAtSalePrice && (
                <span className="text-xs line-through text-ink-subtle">
                  {formatVnd(selectedVariant.compareAtSalePrice)}
                </span>
              )}
            </div>
            {isLoadingSaleStock ? (
              <span className="text-xs text-ink-muted block pt-1">Đang kiểm tra tồn kho...</span>
            ) : saleAvailableQty !== null ? (
              <div className="pt-1 flex items-center gap-1.5 text-xs font-medium">
                {saleAvailableQty > 0 ? (
                  <>
                    <CheckCircle2 className="w-3.5 h-3.5 text-emerald-600" />
                    <span className="text-emerald-700">
                      Còn {saleAvailableQty} sản phẩm có thể mua
                    </span>
                  </>
                ) : (
                  <>
                    <XCircle className="w-3.5 h-3.5 text-red-600" />
                    <span className="text-red-700">Biến thể này hiện đã hết hàng</span>
                  </>
                )}
              </div>
            ) : null}
          </div>

          <div className="flex items-center justify-between p-3 rounded-xl bg-surface-subtle border border-border-default">
            <span className="text-xs font-medium text-ink">Số lượng mua</span>
            <div className="flex items-center gap-1.5">
              <button
                type="button"
                aria-label="Giảm số lượng mua"
                disabled={quantity <= 1}
                onClick={() => setQuantity((q) => Math.max(1, q - 1))}
                className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center disabled:opacity-40 cursor-pointer"
              >
                <Minus className="w-3.5 h-3.5" />
              </button>
              <span className="w-6 text-center font-mono text-xs font-semibold tabular-nums">
                {quantity}
              </span>
              <button
                type="button"
                aria-label="Tăng số lượng mua"
                onClick={() =>
                  setQuantity((q) =>
                    saleAvailableQty !== null
                      ? Math.min(Math.max(1, saleAvailableQty), q + 1)
                      : q + 1
                  )
                }
                disabled={isSaleOutOfStock || (saleAvailableQty !== null && quantity >= saleAvailableQty)}
                className="w-7 h-7 rounded-md border border-border-default bg-surface flex items-center justify-center cursor-pointer disabled:opacity-40"
              >
                <Plus className="w-3.5 h-3.5" />
              </button>
            </div>
          </div>

          <div className="space-y-2.5 pt-1">
            <Button
              variant="primary"
              size="lg"
              className="w-full"
              disabled={
                !selectedVariant ||
                !selectedVariant.salePrice ||
                isSaleOutOfStock ||
                (saleAvailableQty !== null && quantity > saleAvailableQty)
              }
              leftIcon={<ShoppingBag className="w-4 h-4" />}
              onClick={() => {
                if (!selectedVariant || !selectedVariant.salePrice) return;
                saleCartStore.addItem(shopSlug, {
                  variantId: selectedVariant.id,
                  productId: product.id,
                  productTitle: product.title,
                  variantSku: selectedVariant.variantSku,
                  sizeLabel: selectedVariant.sizeLabel,
                  colorLabel: selectedVariant.colorLabel,
                  imageUrl: product.images[0] || null,
                  unitSalePrice: selectedVariant.salePrice,
                  quantity,
                });
                toast.success('Đã thêm vào giỏ mua hàng');
              }}
            >
              Thêm Vào Giỏ Mua
            </Button>

            <Button
              variant="secondary"
              size="md"
              className="w-full"
              disabled={
                !selectedVariant ||
                !selectedVariant.salePrice ||
                isSaleOutOfStock ||
                (saleAvailableQty !== null && quantity > saleAvailableQty)
              }
              onClick={() => {
                if (!selectedVariant || !selectedVariant.salePrice) return;
                saleCartStore.addItem(shopSlug, {
                  variantId: selectedVariant.id,
                  productId: product.id,
                  productTitle: product.title,
                  variantSku: selectedVariant.variantSku,
                  sizeLabel: selectedVariant.sizeLabel,
                  colorLabel: selectedVariant.colorLabel,
                  imageUrl: product.images[0] || null,
                  unitSalePrice: selectedVariant.salePrice,
                  quantity,
                });
                navigate(`/shop/${shopSlug}/checkout/buy`);
              }}
            >
              Mua Ngay — Giữ Hàng 30 Phút
            </Button>

            <Button
              variant="outline"
              size="md"
              className="w-full"
              leftIcon={<Calendar className="w-4 h-4" />}
              onClick={() =>
                navigate(`/shop/${shopSlug}/fitting?variantId=${selectedVariant?.id || ''}`)
              }
            >
              Đặt Lịch Đến Thử & Mua Tại Tiệm
            </Button>
          </div>
        </div>
      )}
    </div>
  );
};
