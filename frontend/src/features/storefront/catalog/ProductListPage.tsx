import React, { useEffect, useMemo, useState } from 'react';
import { useOutletContext, useSearchParams } from 'react-router-dom';
import { catalogApi, type CategoryDto, type ProductDto } from '@/domains/catalog';
import type { Shop } from '@/domains/tenant';
import { FilterToolbar, PageHeader } from '@/shared/patterns';
import { LoadingState, SegmentedControl, Select } from '@/shared/ui';
import { StorefrontProductCard } from './StorefrontProductCard';

export const ProductListPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const [searchParams, setSearchParams] = useSearchParams();

  const [mode, setMode] = useState<'ALL' | 'RENT' | 'SALE'>('ALL');
  const [categoryId, setCategoryId] = useState<string>(
    () => searchParams.get('category') || 'ALL'
  );
  const [search, setSearch] = useState<string>(() => searchParams.get('q') || '');
  const [sortBy, setSortBy] = useState<'DEFAULT' | 'PRICE_ASC' | 'PRICE_DESC'>('DEFAULT');

  const [categories, setCategories] = useState<CategoryDto[]>([]);
  const [products, setProducts] = useState<ProductDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    setCategoryId('ALL');
  }, [shop.slug]);

  useEffect(() => {
    const qParam = searchParams.get('q');
    if (qParam !== null) setSearch(qParam);
  }, [searchParams]);

  useEffect(() => {
    setCategoryId('ALL');
  }, [shop.slug]);

  useEffect(() => {
    let active = true;
    setIsLoading(true);
    Promise.all([
      catalogApi.getStorefrontCategories(shop.slug),
      catalogApi.getStorefrontProducts(shop.slug),
    ])
      .then(([cats, prods]) => {
        if (!active) return;
        setCategories(cats);
        setProducts(prods);
      })
      .catch(() => {
        if (!active) return;
        setProducts([]);
      })
      .finally(() => {
        if (active) setIsLoading(false);
      });
    return () => {
      active = false;
    };
  }, [shop.slug]);

  const categoryChips = useMemo(
    () => [
      { id: 'ALL', label: 'Tất cả danh mục' },
      ...categories.map((c) => ({ id: c.id, label: c.name })),
    ],
    [categories]
  );

  const visibleProducts = useMemo(() => {
    const q = search.trim().toLowerCase();
    const list = products.filter((p) => {
      if (mode === 'RENT' && !p.supportsRental) return false;
      if (mode === 'SALE' && !p.supportsSale) return false;
      if (categoryId !== 'ALL' && p.categoryId !== categoryId) return false;
      if (!q) return true;
      return (
        p.title.toLowerCase().includes(q) ||
        p.sku.toLowerCase().includes(q) ||
        (p.description || '').toLowerCase().includes(q)
      );
    });

    const getMinPrice = (p: ProductDto) =>
      p.variants
        .map((v) =>
          mode === 'SALE'
            ? (v.salePrice ?? Number.MAX_SAFE_INTEGER)
            : mode === 'RENT'
              ? (v.rentalBasePrice ?? Number.MAX_SAFE_INTEGER)
              : (v.rentalBasePrice ?? v.salePrice ?? Number.MAX_SAFE_INTEGER)
        )
        .sort((a, b) => a - b)[0] ?? 0;

    if (sortBy === 'PRICE_ASC') {
      return [...list].sort((a, b) => getMinPrice(a) - getMinPrice(b));
    }
    if (sortBy === 'PRICE_DESC') {
      return [...list].sort((a, b) => getMinPrice(b) - getMinPrice(a));
    }
    return list;
  }, [categoryId, mode, products, search, sortBy]);

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8 space-y-6">
      <PageHeader
        title="Bộ Sưu Tập Trang Phục"
        subtitle="Chọn sản phẩm để xem số lượng còn trống theo ngày và bảng giá thuê / mua chi tiết."
        actions={
          <SegmentedControl
            ariaLabel="Hình thức xem sản phẩm"
            size="sm"
            value={mode}
            onChange={(val) => setMode(val as 'ALL' | 'RENT' | 'SALE')}
            options={[
              { value: 'ALL', label: 'Tất cả' },
              { value: 'RENT', label: 'Cho thuê' },
              { value: 'SALE', label: 'Mua sở hữu' },
            ]}
          />
        }
      />

      <FilterToolbar
        searchValue={search}
        onSearchChange={(val) => {
          setSearch(val);
          const next = new URLSearchParams(searchParams);
          if (val.trim()) next.set('q', val);
          else next.delete('q');
          setSearchParams(next, { replace: true });
        }}
        searchPlaceholder="Tìm tên áo dài, đầm, mã mẫu..."
        filters={categoryChips}
        activeFilterId={categoryId}
        onFilterChange={setCategoryId}
        extraControls={
          <div className="w-44">
            <Select
              aria-label="Sắp xếp sản phẩm"
              sizeVariant="sm"
              value={sortBy}
              onChange={(e) => setSortBy(e.target.value as 'DEFAULT' | 'PRICE_ASC' | 'PRICE_DESC')}
              options={[
                { value: 'DEFAULT', label: 'Mặc định' },
                { value: 'PRICE_ASC', label: 'Giá thấp → cao' },
                { value: 'PRICE_DESC', label: 'Giá cao → thấp' },
              ]}
            />
          </div>
        }
      />

      {isLoading ? (
        <LoadingState message="Đang tải danh sách sản phẩm..." />
      ) : visibleProducts.length === 0 ? (
        <div className="p-12 rounded-2xl border border-dashed border-border-default text-center space-y-1.5">
          <p className="text-sm font-semibold text-ink">Không có sản phẩm phù hợp</p>
          <p className="text-xs text-ink-muted">Thử xóa bộ lọc hoặc tìm bằng từ khóa khác.</p>
        </div>
      ) : (
        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-4 gap-4 sm:gap-5">
          {visibleProducts.map((p) => (
            <StorefrontProductCard key={p.id} shopSlug={shop.slug} product={p} />
          ))}
        </div>
      )}
    </div>
  );
};
