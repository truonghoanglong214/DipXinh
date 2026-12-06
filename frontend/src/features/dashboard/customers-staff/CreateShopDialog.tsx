import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { AlertCircle, CheckCircle2, Store } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { shopApi, type BackendShopResponse } from '@/domains/tenant';
import { ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import type { Shop } from '@/shared/model/domain';
import {
  Button,
  Dialog,
  FormField,
  Input,
  STORE_BRAND_PRESETS,
  Textarea,
} from '@/shared/ui';

export interface CreateShopDialogProps {
  isOpen: boolean;
  onClose: () => void;
  onCreateShop?: (shopData: Omit<Shop, 'id' | 'trialEndsAt'>) => void;
  onSuccess?: (createdShop: BackendShopResponse) => void;
}

function generateSlug(val: string): string {
  return val
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[đĐ]/g, 'd')
    .replace(/[^a-z0-9\s-]/g, '')
    .trim()
    .replace(/\s+/g, '-')
    .replace(/-+/g, '-');
}

export const CreateShopDialog: React.FC<CreateShopDialogProps> = ({
  isOpen,
  onClose,
  onCreateShop,
  onSuccess,
}) => {
  const navigate = useNavigate();
  const { switchShop, refreshShops } = useAuth();

  const [name, setName] = useState('');
  const [slug, setSlug] = useState('');
  const [slugEditedManually, setSlugEditedManually] = useState(false);
  const [phone, setPhone] = useState('');
  const [address, setAddress] = useState('');
  const [description, setDescription] = useState('');
  const [accentColor, setAccentColor] = useState('#713F4B');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState('');

  const handleNameChange = (val: string) => {
    setName(val);
    if (!slugEditedManually) {
      setSlug(generateSlug(val));
    }
  };

  const handleSlugChange = (val: string) => {
    setSlugEditedManually(true);
    setSlug(
      val
        .toLowerCase()
        .replace(/[^a-z0-9-]/g, '')
        .replace(/-+/g, '-')
    );
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setErrorMessage('');

    const trimmedName = name.trim();
    const normalizedSlug = slug.trim().replace(/^-+|-+$/g, '');

    if (!trimmedName) {
      setErrorMessage('Vui lòng nhập tên cửa hàng.');
      return;
    }

    if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(normalizedSlug)) {
      setErrorMessage(
        'Slug chỉ chứa chữ thường không dấu, số và dấu gạch nối (ví dụ: aurora-boutique).'
      );
      return;
    }

    setIsSubmitting(true);

    try {
      let createdShop: BackendShopResponse;

      try {
        createdShop = await shopApi.createShop({
          name: trimmedName,
          slug: normalizedSlug,
        });
      } catch (err) {
        if (err instanceof ApiClientError) {
          if (err.status === 409) {
            throw new Error(`Đường dẫn "${normalizedSlug}" đã tồn tại. Vui lòng chọn tên khác.`);
          }
          if (err.status === 401 || err.status === 403) {
            throw new Error('Phiên đăng nhập đã hết hạn hoặc bạn không có quyền tạo cửa hàng.');
          }
          if (err.isNetworkError) {
            const fallback = demoStore.createShop({
              name: trimmedName,
              slug: normalizedSlug,
              phone: phone.trim() || '0901 000 000',
              address: address.trim() || 'TP. Hồ Chí Minh, Việt Nam',
              description:
                description.trim() || 'Cửa hàng bán và cho thuê trang phục sự kiện.',
              accentColor,
              plan: 'TRIAL',
              bannerUrl: '/images/demo/hero-fashion-rental.jpg',
            });
            createdShop = {
              id: fallback.id,
              name: fallback.name,
              slug: fallback.slug,
              status: 'ACTIVE',
              ownerUserId: 'local-user',
              createdAt: new Date().toISOString(),
            };
          } else {
            throw new Error(err.message || 'Không thể tạo cửa hàng.');
          }
        } else if (err instanceof Error) {
          throw err;
        } else {
          throw new Error('Lỗi không xác định khi tạo cửa hàng.');
        }
      }

      demoStore.syncBackendShops([createdShop]);
      demoStore.updateShopSettings(createdShop.id, {
        phone: phone.trim() || '0901 000 000',
        address: address.trim() || 'TP. Hồ Chí Minh, Việt Nam',
        description:
          description.trim() || 'Cửa hàng bán và cho thuê trang phục sự kiện.',
        accentColor,
      });
      demoStore.setShop(createdShop.id);

      onCreateShop?.({
        name: trimmedName,
        slug: normalizedSlug,
        phone: phone.trim() || '0901 000 000',
        address: address.trim() || 'TP. Hồ Chí Minh, Việt Nam',
        description:
          description.trim() || 'Cửa hàng bán và cho thuê trang phục sự kiện.',
        accentColor,
        plan: 'TRIAL',
        bannerUrl: '/images/demo/hero-fashion-rental.jpg',
      });

      onSuccess?.(createdShop);
      await refreshShops().catch(() => {});
      switchShop(createdShop.slug);
      onClose();
      navigate(`/dashboard/${createdShop.slug}`);
    } catch (err) {
      setErrorMessage(err instanceof Error ? err.message : 'Có lỗi xảy ra khi tạo cửa hàng.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <Dialog
      isOpen={isOpen}
      onClose={onClose}
      maxWidth="lg"
      closeOnBackdropClick={!isSubmitting}
      closeOnEscape={!isSubmitting}
      title={
        <span className="inline-flex items-center gap-2">
          <Store className="w-4 h-4 text-primary" />
          Khởi tạo cửa hàng DịpXinh
        </span>
      }
      description="Kích hoạt gói dùng thử Trial 14 ngày miễn phí (tối đa 50 mã QR và 3 nhân sự)."
    >
      <form onSubmit={handleSubmit} className="space-y-4">
        {errorMessage && (
          <div
            role="alert"
            className="p-3 rounded-lg bg-status-danger-soft border border-status-danger-border flex items-start gap-2 text-xs text-status-danger-text"
          >
            <AlertCircle className="w-4 h-4 text-status-danger shrink-0 mt-0.5" />
            <span>{errorMessage}</span>
          </div>
        )}

        <FormField label="Tên cửa hàng" required>
          <Input
            required
            disabled={isSubmitting}
            value={name}
            onChange={(e) => handleNameChange(e.target.value)}
            placeholder="VD: Áo Dài Thêu Sen Vàng"
          />
        </FormField>

        <div className="space-y-1.5">
          <label className="text-xs font-semibold text-ink block">
            Đường dẫn Storefront công khai (Slug) <span className="text-status-danger">*</span>
          </label>
          <div className="flex items-center rounded-lg border border-border-default bg-surface overflow-hidden focus-within:ring-2 focus-within:ring-ring">
            <span className="px-3 py-2.5 text-xs font-mono text-ink-muted bg-surface-subtle border-r border-border-default select-none">
              /shop/
            </span>
            <input
              type="text"
              required
              disabled={isSubmitting}
              value={slug}
              onChange={(e) => handleSlugChange(e.target.value)}
              placeholder="sen-vang"
              className="w-full px-3 py-2 text-sm font-mono bg-transparent text-ink focus:outline-none disabled:opacity-60"
            />
          </div>
          <p className="text-[11px] text-ink-muted">
            Khách hàng sẽ truy cập tại:{' '}
            <code className="font-mono text-primary">/shop/{slug || 'ten-shop'}</code>
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
          <FormField label="Số điện thoại hotline">
            <Input
              disabled={isSubmitting}
              value={phone}
              onChange={(e) => setPhone(e.target.value)}
              placeholder="0908 123 456"
            />
          </FormField>

          <div className="space-y-1.5">
            <label className="text-xs font-semibold text-ink block">Màu thương hiệu nhấn</label>
            <div className="flex items-center gap-2 flex-wrap">
              {STORE_BRAND_PRESETS.map((preset) => (
                <button
                  key={preset.id}
                  type="button"
                  title={preset.name}
                  disabled={isSubmitting}
                  onClick={() => setAccentColor(preset.primary)}
                  className="w-7 h-7 rounded-full border-2 transition-transform hover:scale-110 cursor-pointer"
                  style={{
                    backgroundColor: preset.primary,
                    borderColor:
                      accentColor.toUpperCase() === preset.primary.toUpperCase()
                        ? 'var(--color-ink)'
                        : 'transparent',
                  }}
                />
              ))}
              <input
                type="color"
                aria-label="Chọn màu thương hiệu tùy chỉnh"
                disabled={isSubmitting}
                value={accentColor}
                onChange={(e) => setAccentColor(e.target.value)}
                className="w-7 h-7 rounded-md border border-border-default cursor-pointer"
              />
            </div>
          </div>
        </div>

        <FormField label="Địa chỉ cửa hàng">
          <Input
            disabled={isSubmitting}
            value={address}
            onChange={(e) => setAddress(e.target.value)}
            placeholder="VD: 88 Đồng Khởi, Quận 1, TP. Hồ Chí Minh"
          />
        </FormField>

        <FormField label="Mô tả ngắn">
          <Textarea
            rows={2}
            disabled={isSubmitting}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Giới thiệu dòng trang phục chủ đạo của cửa hàng..."
          />
        </FormField>

        <div className="p-3 rounded-xl bg-status-success-soft border border-status-success-border flex items-start gap-2.5 text-xs text-status-success-text">
          <CheckCircle2 className="w-4 h-4 text-status-success shrink-0 mt-0.5" />
          <span>
            <strong>Gói Trial 14 ngày miễn phí:</strong> Tự động khởi tạo 3 vai trò chuẩn (Owner / Manager / Staff), chính sách thuê 1A–8A mặc định và trang Storefront riêng.
          </span>
        </div>

        <div className="flex items-center justify-end gap-2.5 pt-3 border-t border-border-default">
          <Button variant="outline" size="sm" onClick={onClose} disabled={isSubmitting}>
            Hủy bỏ
          </Button>
          <Button type="submit" variant="primary" size="sm" isLoading={isSubmitting}>
            Hoàn tất &amp; Mở Dashboard
          </Button>
        </div>
      </form>
    </Dialog>
  );
};
