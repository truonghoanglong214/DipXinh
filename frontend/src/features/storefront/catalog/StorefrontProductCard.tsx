import React from 'react';
import { Link } from 'react-router-dom';
import { Sparkles } from 'lucide-react';
import type { ProductDto } from '@/domains/catalog';
import { Badge } from '@/shared/ui';
import { formatVnd } from '@/shared/utils';

export interface StorefrontProductCardProps {
  shopSlug: string;
  product: ProductDto;
}

export const StorefrontProductCard: React.FC<StorefrontProductCardProps> = ({
  shopSlug,
  product,
}) => {
  const minRentalPrice = product.variants
    .map((v) => v.rentalBasePrice)
    .filter((p): p is number => typeof p === 'number' && p >= 0)
    .sort((a, b) => a - b)[0];

  const minSalePrice = product.variants
    .map((v) => v.salePrice)
    .filter((p): p is number => typeof p === 'number' && p >= 0)
    .sort((a, b) => a - b)[0];

  const coverUrl = product.images[0];

  return (
    <Link
      to={`/shop/${shopSlug}/products/${product.id}`}
      className="group block rounded-2xl border border-border-default bg-surface overflow-hidden transition-transform duration-200 hover:-translate-y-0.5 hover:border-primary/40 shadow-card"
    >
      <div className="relative aspect-[3/4] bg-surface-subtle overflow-hidden">
        {coverUrl ? (
          <img
            src={coverUrl}
            alt={product.title}
            loading="lazy"
            className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-[1.03]"
          />
        ) : (
          <div className="w-full h-full flex flex-col items-center justify-center text-ink-subtle gap-2 p-4">
            <Sparkles className="w-7 h-7" />
            <span className="text-[11px] font-medium text-center">{product.title}</span>
          </div>
        )}

        <div className="absolute top-2.5 left-2.5 flex flex-wrap gap-1">
          {product.supportsRental && (
            <Badge tone="primary" styleVariant="solid" size="sm">
              Cho thuê
            </Badge>
          )}
          {product.supportsSale && (
            <Badge tone="info" styleVariant="solid" size="sm">
              Có bán
            </Badge>
          )}
        </div>
      </div>

      <div className="p-3.5 space-y-1.5">
        <h3 className="text-sm font-semibold text-ink line-clamp-1 group-hover:text-primary transition-colors">
          {product.title}
        </h3>
        <p className="text-[11px] text-ink-muted line-clamp-1">
          {product.variants.length} lựa chọn Size / Màu
        </p>

        <div className="pt-1 flex flex-wrap items-baseline justify-between gap-2 font-mono tabular-nums">
          {product.supportsRental && minRentalPrice !== undefined && (
            <span className="text-xs font-bold text-primary">
              Thuê từ {formatVnd(minRentalPrice)}
            </span>
          )}
          {product.supportsSale && minSalePrice !== undefined && (
            <span className="text-[11px] text-ink-muted">Mua {formatVnd(minSalePrice)}</span>
          )}
        </div>
      </div>
    </Link>
  );
};
