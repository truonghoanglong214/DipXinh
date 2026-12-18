import React, { useEffect, useState } from 'react';
import { ImagePlus, Plus, Trash2 } from 'lucide-react';
import {
  catalogApi,
  type AccessoryTemplate,
  type CategoryDto,
  type CreateVariantPayload,
  type ProductDto,
} from '@/domains/catalog';
import {
  Button,
  Checkbox,
  Drawer,
  FormField,
  Input,
  MoneyInput,
  Select,
  Switch,
  Textarea,
  useToast,
} from '@/shared/ui';
import { AccessoryChecklistEditor } from './AccessoryChecklistEditor';

export interface ProductFormDrawerProps {
  shopId: string;
  product: ProductDto | null;
  categories: CategoryDto[];
  isOpen: boolean;
  onClose: () => void;
  onSaved: () => void;
  onCategoryCreated: (cat: CategoryDto) => void;
}

interface VariantDraft extends CreateVariantPayload {
  id?: string;
}

function createEmptyVariant(skuPrefix: string, index: number): VariantDraft {
  return {
    variantSku: `${skuPrefix || 'SKU'}-V${index + 1}`,
    sizeLabel: 'S',
    colorLabel: 'Đỏ',
    garmentMeasurements: '',
    rentalBasePrice: 300000,
    rentalBaseDays: 1,
    rentalExtraDayPrice: 100000,
    securityDepositAmount: 500000,
    salePrice: null,
    compareAtSalePrice: null,
  };
}

export const ProductFormDrawer: React.FC<ProductFormDrawerProps> = ({
  shopId,
  product,
  categories,
  isOpen,
  onClose,
  onSaved,
  onCategoryCreated,
}) => {
  const { toast } = useToast();
  const isEditing = Boolean(product);

  const [sku, setSku] = useState('');
  const [title, setTitle] = useState('');
  const [categoryId, setCategoryId] = useState('');
  const [newCategoryName, setNewCategoryName] = useState('');
  const [description, setDescription] = useState('');
  const [supportsRental, setSupportsRental] = useState(true);
  const [supportsSale, setSupportsSale] = useState(false);
  const [isPublished, setIsPublished] = useState(true);
  const [images, setImages] = useState<string[]>([]);
  const [accessories, setAccessories] = useState<AccessoryTemplate[]>([]);
  const [variants, setVariants] = useState<VariantDraft[]>([]);
  const [isUploading, setIsUploading] = useState(false);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (!isOpen) return;
    setErrorMsg(null);
    if (product) {
      setSku(product.sku);
      setTitle(product.title);
      setCategoryId(product.categoryId || '');
      setDescription(product.description || '');
      setSupportsRental(product.supportsRental);
      setSupportsSale(product.supportsSale);
      setIsPublished(product.isPublished);
      setImages(product.images || []);
      setAccessories(product.includedAccessories || []);
      setVariants(
        product.variants.map((v) => ({
          id: v.id,
          variantSku: v.variantSku,
          sizeLabel: v.sizeLabel || '',
          colorLabel: v.colorLabel || '',
          garmentMeasurements: v.garmentMeasurements || '',
          rentalBasePrice: v.rentalBasePrice,
          rentalBaseDays: v.rentalBaseDays || 1,
          rentalExtraDayPrice: v.rentalExtraDayPrice,
          securityDepositAmount: v.securityDepositAmount || 0,
          salePrice: v.salePrice,
          compareAtSalePrice: v.compareAtSalePrice ?? null,
        }))
      );
    } else {
      const autoSku = `DX-${Math.random().toString(36).slice(2, 6).toUpperCase()}`;
      setSku(autoSku);
      setTitle('');
      setCategoryId('');
      setDescription('');
      setSupportsRental(true);
      setSupportsSale(false);
      setIsPublished(true);
      setImages([]);
      setAccessories([]);
      setVariants([createEmptyVariant(autoSku, 0)]);
    }
  }, [isOpen, product]);

  const handleUploadImage = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    setIsUploading(true);
    try {
      const url = await catalogApi.uploadMedia(shopId, file);
      setImages((prev) => [...prev, url]);
      toast.success('Đã tải ảnh sản phẩm lên');
    } catch (err) {
      toast.error('Tải ảnh thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsUploading(false);
      e.target.value = '';
    }
  };

  const handleQuickCreateCategory = async () => {
    const name = newCategoryName.trim();
    if (!name) return;
    try {
      const created = await catalogApi.createCategory(shopId, name);
      onCategoryCreated(created);
      setCategoryId(created.id);
      setNewCategoryName('');
      toast.success(`Đã tạo danh mục "${created.name}"`);
    } catch (err) {
      toast.error('Không thể tạo danh mục', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMsg(null);
    if (!supportsRental && !supportsSale) {
      setErrorMsg('Sản phẩm phải bật ít nhất một hình thức: Cho thuê hoặc Bán.');
      return;
    }
    if (!title.trim() || (!isEditing && !sku.trim())) {
      setErrorMsg('Vui lòng nhập đầy đủ mã SKU và tên sản phẩm.');
      return;
    }
    if (variants.length === 0) {
      setErrorMsg('Sản phẩm phải có ít nhất 1 biến thể Size / Màu.');
      return;
    }
    for (const v of variants) {
      if (supportsRental && (!v.rentalBasePrice || v.rentalBasePrice <= 0)) {
        setErrorMsg('Mỗi biến thể cho thuê phải có giá thuê cơ bản > 0.');
        return;
      }
      if (supportsSale && (!v.salePrice || v.salePrice <= 0)) {
        setErrorMsg('Mỗi biến thể bán phải có giá bán > 0.');
        return;
      }
      if (
        supportsSale &&
        v.compareAtSalePrice != null &&
        v.salePrice != null &&
        v.compareAtSalePrice < v.salePrice
      ) {
        setErrorMsg('Giá gốc (so sánh) phải lớn hơn hoặc bằng giá bán.');
        return;
      }
    }

    setIsSubmitting(true);
    try {
      if (isEditing && product) {
        await catalogApi.updateProduct(shopId, product.id, {
          categoryId: categoryId || null,
          title: title.trim(),
          description: description.trim(),
          supportsRental,
          supportsSale,
          isPublished,
          includedAccessories: accessories,
          images,
        });
        for (const v of variants) {
          if (v.id) {
            await catalogApi.updateVariant(shopId, product.id, v.id, v);
          } else {
            await catalogApi.addVariant(shopId, product.id, v);
          }
        }
        toast.success(`Đã cập nhật sản phẩm "${title.trim()}"`);
      } else {
        await catalogApi.createProduct(shopId, {
          categoryId: categoryId || null,
          sku: sku.trim(),
          title: title.trim(),
          description: description.trim(),
          supportsRental,
          supportsSale,
          isPublished,
          includedAccessories: accessories,
          images,
          variants,
        });
        toast.success(`Đã tạo sản phẩm "${title.trim()}"`);
      }
      onSaved();
      onClose();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể lưu sản phẩm.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Drawer
      isOpen={isOpen}
      onClose={onClose}
      size="xl"
      mobileSheet
      title={isEditing ? `Chỉnh sửa: ${product?.title}` : 'Thêm sản phẩm & bảng giá trực tiếp'}
      description="Cấu hình thông tin sản phẩm, ảnh mẫu, phụ kiện đi kèm và giá thuê/bán trực tiếp trên từng biến thể."
      footer={
        <div className="flex items-center justify-end gap-2 w-full">
          <Button variant="ghost" size="sm" onClick={onClose}>
            Hủy
          </Button>
          <Button
            type="submit"
            form="product-form"
            variant="primary"
            size="sm"
            isLoading={isSubmitting}
          >
            {isEditing ? 'Lưu thay đổi' : 'Tạo sản phẩm'}
          </Button>
        </div>
      }
    >
      <form id="product-form" onSubmit={handleSubmit} className="space-y-6">
        {/* 1. Basic Info */}
        <section className="space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              1. Thông tin cơ bản & Hình thức kinh doanh
            </h3>
            <Switch
              checked={isPublished}
              onChange={(checked) => setIsPublished(checked)}
              label="Hiển thị trên Storefront"
            />
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <FormField label="Mã SKU" required>
              <Input
                id="prod-sku"
                value={sku}
                onChange={(e) => setSku(e.target.value)}
                disabled={isEditing}
                required
              />
            </FormField>
            <FormField label="Tên sản phẩm" className="sm:col-span-2" required>
              <Input
                id="prod-title"
                value={title}
                onChange={(e) => setTitle(e.target.value)}
                placeholder="VD: Áo dài Lụa Tơ Tằm Sen Vàng"
                required
              />
            </FormField>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 items-end">
            <FormField label="Danh mục">
              <Select
                id="prod-cat"
                value={categoryId}
                onChange={(e) => setCategoryId(e.target.value)}
                options={[
                  { value: '', label: 'Chưa phân loại' },
                  ...categories.map((c) => ({ value: c.id, label: c.name })),
                ]}
              />
            </FormField>
            <div className="flex items-end gap-2">
              <Input
                aria-label="Tên danh mục mới"
                value={newCategoryName}
                onChange={(e) => setNewCategoryName(e.target.value)}
                placeholder="Tạo nhanh danh mục mới..."
              />
              <Button type="button" variant="outline" size="md" onClick={handleQuickCreateCategory}>
                Thêm
              </Button>
            </div>
          </div>

          <FormField label="Mô tả chất liệu / form dáng">
            <Textarea
              id="prod-desc"
              rows={2}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Mô tả chất vải, độ co giãn, lưu ý mặc..."
            />
          </FormField>

          <div className="flex flex-wrap items-center gap-6 pt-1">
            <Checkbox
              checked={supportsRental}
              onChange={(checked) => setSupportsRental(checked)}
              label="Hỗ trợ Cho thuê"
            />
            <Checkbox
              checked={supportsSale}
              onChange={(checked) => setSupportsSale(checked)}
              label="Hỗ trợ Bán sở hữu"
            />
          </div>
        </section>

        {/* 2. Product Images */}
        <section className="space-y-2.5 pt-4 border-t border-border-subtle">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              2. Thư viện ảnh ({images.length})
            </h3>
            <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-border-default bg-surface hover:bg-surface-subtle text-xs font-medium text-ink cursor-pointer">
              <ImagePlus className="w-3.5 h-3.5 text-primary" />
              <span>{isUploading ? 'Đang tải...' : 'Tải ảnh lên'}</span>
              <input
                type="file"
                accept="image/jpeg,image/png,image/webp"
                onChange={handleUploadImage}
                disabled={isUploading}
                className="sr-only"
              />
            </label>
          </div>
          {images.length > 0 && (
            <div className="flex flex-wrap gap-3">
              {images.map((url, idx) => (
                <div
                  key={`${url}-${idx}`}
                  className="relative w-20 aspect-[3/4] rounded-lg overflow-hidden border border-border-default bg-surface-subtle group"
                >
                  <img src={url} alt="" className="w-full h-full object-cover" />
                  <button
                    type="button"
                    aria-label="Xóa ảnh"
                    onClick={() => setImages((prev) => prev.filter((_, i) => i !== idx))}
                    className="absolute top-1 right-1 p-1 rounded bg-black/60 text-white opacity-0 group-hover:opacity-100 transition-opacity cursor-pointer"
                  >
                    <Trash2 className="w-3 h-3" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        {/* 3. Included Accessories Checklist */}
        <section className="space-y-2.5 pt-4 border-t border-border-subtle">
          <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
            3. Checklist phụ kiện đi kèm mặc định
          </h3>
          <AccessoryChecklistEditor value={accessories} onChange={setAccessories} />
        </section>

        {/* 4. Variants & Direct Pricing */}
        <section className="space-y-3 pt-4 border-t border-border-subtle">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              4. Biến thể Size / Màu & Bảng giá trực tiếp ({variants.length})
            </h3>
            <Button
              type="button"
              variant="outline"
              size="sm"
              leftIcon={<Plus className="w-3.5 h-3.5" />}
              onClick={() =>
                setVariants((prev) => [...prev, createEmptyVariant(sku, prev.length)])
              }
            >
              Thêm biến thể
            </Button>
          </div>

          <div className="space-y-3">
            {variants.map((v, idx) => (
              <div
                key={v.id || idx}
                className="p-3.5 rounded-xl border border-border-default bg-surface-subtle/40 space-y-3"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-ink">Biến thể #{idx + 1}</span>
                  {!v.id && variants.length > 1 && (
                    <button
                      type="button"
                      onClick={() => setVariants((prev) => prev.filter((_, i) => i !== idx))}
                      className="text-xs text-status-danger hover:underline cursor-pointer"
                    >
                      Xóa biến thể
                    </button>
                  )}
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                  <FormField label="Mã biến thể (SKU)" required>
                    <Input
                      id={`v-sku-${idx}`}
                      value={v.variantSku}
                      disabled={Boolean(v.id)}
                      onChange={(e) =>
                        setVariants((prev) =>
                          prev.map((item, i) =>
                            i === idx ? { ...item, variantSku: e.target.value } : item
                          )
                        )
                      }
                      required
                    />
                  </FormField>
                  <FormField label="Size">
                    <Input
                      id={`v-size-${idx}`}
                      value={v.sizeLabel || ''}
                      onChange={(e) =>
                        setVariants((prev) =>
                          prev.map((item, i) =>
                            i === idx ? { ...item, sizeLabel: e.target.value } : item
                          )
                        )
                      }
                      placeholder="S / M / L"
                    />
                  </FormField>
                  <FormField label="Màu sắc">
                    <Input
                      id={`v-color-${idx}`}
                      value={v.colorLabel || ''}
                      onChange={(e) =>
                        setVariants((prev) =>
                          prev.map((item, i) =>
                            i === idx ? { ...item, colorLabel: e.target.value } : item
                          )
                        )
                      }
                      placeholder="Đỏ rượu / Kem"
                    />
                  </FormField>
                </div>

                {supportsRental && (
                  <div className="grid grid-cols-1 sm:grid-cols-4 gap-2.5">
                    <FormField label="Giá thuê gói cơ bản">
                      <MoneyInput
                        id={`v-rbase-${idx}`}
                        value={v.rentalBasePrice || 0}
                        onChange={(val) =>
                          setVariants((prev) =>
                            prev.map((item, i) =>
                              i === idx ? { ...item, rentalBasePrice: val } : item
                            )
                          )
                        }
                      />
                    </FormField>
                    <FormField label="Số ngày gói cơ bản">
                      <Input
                        id={`v-rdays-${idx}`}
                        type="number"
                        min={1}
                        value={v.rentalBaseDays || 1}
                        onChange={(e) =>
                          setVariants((prev) =>
                            prev.map((item, i) =>
                              i === idx
                                ? { ...item, rentalBaseDays: Math.max(1, Number(e.target.value) || 1) }
                                : item
                            )
                          )
                        }
                      />
                    </FormField>
                    <FormField label="Giá mỗi ngày thêm">
                      <MoneyInput
                        id={`v-rextra-${idx}`}
                        value={v.rentalExtraDayPrice || 0}
                        onChange={(val) =>
                          setVariants((prev) =>
                            prev.map((item, i) =>
                              i === idx ? { ...item, rentalExtraDayPrice: val } : item
                            )
                          )
                        }
                      />
                    </FormField>
                    <FormField label="Tiền cọc thế chân">
                      <MoneyInput
                        id={`v-dep-${idx}`}
                        value={v.securityDepositAmount || 0}
                        onChange={(val) =>
                          setVariants((prev) =>
                            prev.map((item, i) =>
                              i === idx ? { ...item, securityDepositAmount: val } : item
                            )
                          )
                        }
                      />
                    </FormField>
                  </div>
                )}

                {supportsSale && (
                  <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <FormField label="Giá bán sở hữu">
                      <MoneyInput
                        id={`v-sale-${idx}`}
                        value={v.salePrice || 0}
                        onChange={(val) =>
                          setVariants((prev) =>
                            prev.map((item, i) => (i === idx ? { ...item, salePrice: val } : item))
                          )
                        }
                      />
                    </FormField>
                    <FormField label="Giá gốc (tùy chọn)">
                      <MoneyInput
                        id={`v-cmp-${idx}`}
                        value={v.compareAtSalePrice || 0}
                        onChange={(val) =>
                          setVariants((prev) =>
                            prev.map((item, i) =>
                              i === idx
                                ? { ...item, compareAtSalePrice: val > 0 ? val : null }
                                : item
                            )
                          )
                        }
                      />
                    </FormField>
                  </div>
                )}
              </div>
            ))}
          </div>
        </section>

        {errorMsg && (
          <p role="alert" className="text-xs text-status-danger-text bg-status-danger-soft border border-status-danger-border rounded-lg p-3">
            {errorMsg}
          </p>
        )}
      </form>
    </Drawer>
  );
};
