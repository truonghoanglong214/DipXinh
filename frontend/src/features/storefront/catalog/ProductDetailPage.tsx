import React, { useEffect, useState } from 'react';
import { Link, useOutletContext, useParams } from 'react-router-dom';
import { ArrowLeft, Check, Sparkles } from 'lucide-react';
import { catalogApi, type ProductDto } from '@/domains/catalog';
import type { Shop } from '@/shared/model/domain';
import { Badge, LoadingState } from '@/shared/ui';
import { RentVsBuyPanel } from './RentVsBuyPanel';

export const ProductDetailPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { productId } = useParams<{ productId: string }>();

  const [product, setProduct] = useState<ProductDto | null>(null);
  const [activeImageIdx, setActiveImageIdx] = useState(0);
  const [isLoading, setIsLoading] = useState(true);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  useEffect(() => {
    if (!productId) return;
    let active = true;
    setIsLoading(true);
    setErrorMsg(null);
    catalogApi
      .getStorefrontProductDetail(shop.slug, productId)
      .then((res) => {
        if (!active) return;
        setProduct(res);
        setActiveImageIdx(0);
      })
      .catch((err) => {
        if (!active) return;
        setErrorMsg(err instanceof Error ? err.message : 'Không tìm thấy sản phẩm.');
      })
      .finally(() => {
        if (active) setIsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [productId, shop.slug]);

  if (isLoading) {
    return (
      <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-16">
        <LoadingState message="Đang tải thông tin trang phục..." />
      </div>
    );
  }

  if (!product || errorMsg) {
    return (
      <div className="max-w-3xl mx-auto px-4 py-16 text-center space-y-4">
        <h1 className="text-xl font-bold text-ink">{errorMsg || 'Sản phẩm không tồn tại'}</h1>
        <Link
          to={`/shop/${shop.slug}/products`}
          className="inline-flex items-center gap-1.5 text-xs font-semibold text-primary hover:underline"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          Quay lại bộ sưu tập
        </Link>
      </div>
    );
  }

  const activeImage = product.images[activeImageIdx];

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <Link
        to={`/shop/${shop.slug}/products`}
        className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink"
      >
        <ArrowLeft className="w-3.5 h-3.5" />
        Quay lại bộ sưu tập {shop.name}
      </Link>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-8 items-start">
        {/* Left: Photo Gallery + Specs + Included Accessories */}
        <div className="lg:col-span-6 space-y-5">
          <div className="aspect-[3/4] rounded-2xl border border-border-default bg-surface-subtle overflow-hidden flex items-center justify-center">
            {activeImage ? (
              <img
                src={activeImage}
                alt={product.title}
                className="w-full h-full object-cover"
              />
            ) : (
              <div className="flex flex-col items-center gap-2 text-ink-subtle p-6">
                <Sparkles className="w-10 h-10" />
                <span className="text-xs">{product.title}</span>
              </div>
            )}
          </div>

          {product.images.length > 1 && (
            <div className="flex flex-wrap gap-2.5">
              {product.images.map((url, idx) => (
                <button
                  key={`${url}-${idx}`}
                  type="button"
                  onClick={() => setActiveImageIdx(idx)}
                  className={`w-16 aspect-[3/4] rounded-lg overflow-hidden border-2 cursor-pointer transition-colors ${
                    idx === activeImageIdx ? 'border-primary' : 'border-transparent opacity-70 hover:opacity-100'
                  }`}
                >
                  <img src={url} alt="" className="w-full h-full object-cover" />
                </button>
              ))}
            </div>
          )}

          {product.includedAccessories.length > 0 && (
            <div className="p-4 rounded-xl border border-border-default bg-surface space-y-2.5">
              <h2 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
                Phụ kiện đi kèm miễn phí
              </h2>
              <ul className="grid grid-cols-1 sm:grid-cols-2 gap-2 text-xs text-ink">
                {product.includedAccessories.map((acc, idx) => (
                  <li key={`${acc.name}-${idx}`} className="flex items-center gap-2">
                    <Check className="w-3.5 h-3.5 text-status-success shrink-0" />
                    <span>
                      {acc.name} <strong className="font-mono text-ink-muted">×{acc.qty}</strong>
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>

        {/* Right: Title + Rent vs Buy Availability Panel */}
        <div className="lg:col-span-6 space-y-5">
          <div className="space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <span className="font-mono text-xs text-ink-muted">{product.sku}</span>
              {product.supportsRental && <Badge tone="primary" size="sm">Cho thuê</Badge>}
              {product.supportsSale && <Badge tone="info" size="sm">Có bán</Badge>}
            </div>
            <h1 className="font-display text-2xl sm:text-3xl font-bold text-ink leading-tight">
              {product.title}
            </h1>
            {product.description && (
              <p className="text-sm text-ink-muted leading-relaxed">{product.description}</p>
            )}
          </div>

          <RentVsBuyPanel shopSlug={shop.slug} product={product} />
        </div>
      </div>
    </div>
  );
};
