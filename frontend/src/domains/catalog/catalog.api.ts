import { demoStore } from '@/devtools/demo-store';
import { apiClient, ApiClientError, tokenManager } from '@/shared/http';
import type {
  AccessoryTemplate,
  CategoryDto,
  CreateVariantPayload,
  ProductDto,
  ProductRentalAvailabilityDto,
  ProductVariantDto,
  SaveProductPayload,
} from './catalog.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';
const BASE_URL = (import.meta.env.VITE_API_URL as string) || '';

interface BackendProductDto {
  id: string;
  shopId: string;
  categoryId?: string | null;
  sku: string;
  title: string;
  description?: string;
  supportsRental: boolean;
  supportsSale: boolean;
  isPublished: boolean;
  includedAccessories: string | AccessoryTemplate[];
  images: string | string[];
  createdAt: string;
  variants: ProductVariantDto[];
}

export function parseAccessoriesJson(raw: string | AccessoryTemplate[] | undefined): AccessoryTemplate[] {
  if (!raw) return [];
  if (Array.isArray(raw)) {
    return raw.map((item) =>
      typeof item === 'string' ? { name: item, qty: 1 } : { name: item.name, qty: Math.max(1, item.qty || 1) }
    );
  }
  try {
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed
      .map((item) => {
        if (typeof item === 'string') return { name: item.trim(), qty: 1 };
        if (item && typeof item === 'object' && typeof item.name === 'string') {
          return { name: item.name.trim(), qty: Math.max(1, Number(item.qty) || 1) };
        }
        return null;
      })
      .filter((x): x is AccessoryTemplate => Boolean(x && x.name));
  } catch {
    return [];
  }
}

export function parseImagesJson(raw: string | string[] | undefined): string[] {
  if (!raw) return [];
  if (Array.isArray(raw)) return raw.filter(Boolean);
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.filter((u): u is string => typeof u === 'string' && u.length > 0) : [];
  } catch {
    return [];
  }
}

function mapProduct(raw: BackendProductDto): ProductDto {
  return {
    id: raw.id,
    shopId: raw.shopId,
    categoryId: raw.categoryId ?? null,
    sku: raw.sku,
    title: raw.title,
    description: raw.description,
    supportsRental: raw.supportsRental,
    supportsSale: raw.supportsSale,
    isPublished: raw.isPublished,
    includedAccessories: parseAccessoriesJson(raw.includedAccessories),
    images: parseImagesJson(raw.images),
    createdAt: raw.createdAt,
    variants: raw.variants || [],
  };
}

function isFallbackEligible(err: unknown): boolean {
  return (
    DEMO_FALLBACK_ENABLED &&
    err instanceof ApiClientError &&
    (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
  );
}

function mapDemoProducts(shopId: string): ProductDto[] {
  const state = demoStore.getState();
  return state.products
    .filter((p) => p.shopId === shopId)
    .map((p, idx) => ({
      id: p.id,
      shopId: p.shopId,
      categoryId: null,
      sku: `DEMO-${idx + 1}`,
      title: p.title,
      description: p.description,
      supportsRental: p.rentalPrice > 0,
      supportsSale: Boolean(p.salePrice && p.salePrice > 0),
      isPublished: true,
      includedAccessories: [
        { name: 'Quần lụa đi kèm', qty: 1 },
        { name: 'Mấn đội đầu', qty: 1 },
      ],
      images: p.images || [],
      createdAt: new Date().toISOString(),
      variants: (p.variants || []).map((v) => ({
        id: v.id,
        variantSku: `${p.id}-${v.size}-${v.color}`.toUpperCase(),
        sizeLabel: v.size,
        colorLabel: v.color,
        rentalBasePrice: p.rentalPrice,
        rentalBaseDays: 1,
        rentalExtraDayPrice: Math.round(p.rentalPrice * 0.35),
        securityDepositAmount: p.depositPrice,
        salePrice: p.salePrice ?? null,
      })),
    }));
}

export const catalogApi = {
  listCategories: async (shopId: string): Promise<CategoryDto[]> => {
    try {
      return await apiClient.get<CategoryDto[]>(`/v1/shops/${encodeURIComponent(shopId)}/categories`);
    } catch (err) {
      if (isFallbackEligible(err)) {
        return [
          { id: 'cat-ao-dai', shopId, name: 'Áo dài thiết kế' },
          { id: 'cat-da-hoi', shopId, name: 'Đầm dạ hội' },
          { id: 'cat-vest', shopId, name: 'Vest & Suit' },
        ];
      }
      throw err;
    }
  },

  createCategory: async (shopId: string, name: string, parentId?: string | null): Promise<CategoryDto> => {
    return apiClient.post<CategoryDto>(`/v1/shops/${encodeURIComponent(shopId)}/categories`, {
      name,
      parentId: parentId || null,
    });
  },

  deleteCategory: async (shopId: string, categoryId: string): Promise<void> => {
    await apiClient.delete(`/v1/shops/${encodeURIComponent(shopId)}/categories/${encodeURIComponent(categoryId)}`);
  },

  listProducts: async (
    shopId: string,
    filter?: { categoryId?: string; search?: string; publishedOnly?: boolean }
  ): Promise<ProductDto[]> => {
    try {
      const rows = await apiClient.get<BackendProductDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/products`,
        {
          params: {
            categoryId: filter?.categoryId || undefined,
            search: filter?.search || undefined,
            publishedOnly: filter?.publishedOnly,
          },
        }
      );
      return rows.map(mapProduct);
    } catch (err) {
      if (isFallbackEligible(err)) {
        return mapDemoProducts(shopId);
      }
      throw err;
    }
  },

  getProduct: async (shopId: string, productId: string): Promise<ProductDto> => {
    const raw = await apiClient.get<BackendProductDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}`
    );
    return mapProduct(raw);
  },

  createProduct: async (shopId: string, payload: SaveProductPayload): Promise<ProductDto> => {
    const raw = await apiClient.post<BackendProductDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products`,
      {
        categoryId: payload.categoryId || null,
        sku: payload.sku,
        title: payload.title,
        description: payload.description || '',
        supportsRental: payload.supportsRental,
        supportsSale: payload.supportsSale,
        isPublished: payload.isPublished,
        includedAccessories: JSON.stringify(payload.includedAccessories || []),
        images: JSON.stringify(payload.images || []),
        variants: payload.variants || [],
      }
    );
    return mapProduct(raw);
  },

  updateProduct: async (
    shopId: string,
    productId: string,
    payload: SaveProductPayload
  ): Promise<ProductDto> => {
    const raw = await apiClient.put<BackendProductDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}`,
      {
        categoryId: payload.categoryId || null,
        title: payload.title,
        description: payload.description || '',
        supportsRental: payload.supportsRental,
        supportsSale: payload.supportsSale,
        isPublished: payload.isPublished,
        includedAccessories: JSON.stringify(payload.includedAccessories || []),
        images: JSON.stringify(payload.images || []),
      }
    );
    return mapProduct(raw);
  },

  addVariant: async (
    shopId: string,
    productId: string,
    payload: CreateVariantPayload
  ): Promise<ProductVariantDto> => {
    return apiClient.post<ProductVariantDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}/variants`,
      payload
    );
  },

  updateVariant: async (
    shopId: string,
    productId: string,
    variantId: string,
    payload: CreateVariantPayload
  ): Promise<ProductVariantDto> => {
    return apiClient.put<ProductVariantDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}/variants/${encodeURIComponent(variantId)}`,
      payload
    );
  },

  uploadMedia: async (shopId: string, file: File): Promise<string> => {
    const formData = new FormData();
    formData.append('file', file);
    const token = tokenManager.getAccessToken();
    const res = await fetch(`${BASE_URL}/v1/shops/${encodeURIComponent(shopId)}/media/upload`, {
      method: 'POST',
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
      credentials: 'include',
      body: formData,
    });
    if (!res.ok) {
      throw new ApiClientError({
        status: res.status,
        message: 'Không thể tải ảnh lên máy chủ.',
      });
    }
    const data = (await res.json()) as { url: string };
    return data.url;
  },

  getStorefrontCategories: async (slug: string): Promise<CategoryDto[]> => {
    try {
      return await apiClient.get<CategoryDto[]>(
        `/v1/storefront/shops/${encodeURIComponent(slug)}/categories`,
        { skipAuth: true }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        const shop =
          demoStore.getState().shops.find((s) => s.slug === slug) || demoStore.getCurrentShop();
        const uniqueCats = Array.from(
          new Set(
            demoStore
              .getState()
              .products.filter((p) => p.shopId === shop.id)
              .map((p) => p.category)
              .filter(Boolean)
          )
        );
        return uniqueCats.map((name, idx) => ({ id: `cat-${idx}`, shopId: shop.id, name }));
      }
      throw err;
    }
  },

  getStorefrontProducts: async (
    slug: string,
    filter?: { categoryId?: string; mode?: 'RENT' | 'SALE'; search?: string }
  ): Promise<ProductDto[]> => {
    try {
      const rows = await apiClient.get<BackendProductDto[]>(
        `/v1/storefront/shops/${encodeURIComponent(slug)}/products`,
        {
          skipAuth: true,
          params: {
            categoryId: filter?.categoryId || undefined,
            mode: filter?.mode || undefined,
            search: filter?.search || undefined,
          },
        }
      );
      return rows.map(mapProduct);
    } catch (err) {
      if (isFallbackEligible(err)) {
        const shop = demoStore.getState().shops.find((s) => s.slug === slug) || demoStore.getCurrentShop();
        return mapDemoProducts(shop.id).filter((p) => p.isPublished);
      }
      throw err;
    }
  },

  getStorefrontProductDetail: async (slug: string, productId: string): Promise<ProductDto> => {
    try {
      const raw = await apiClient.get<BackendProductDto>(
        `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}`,
        { skipAuth: true }
      );
      return mapProduct(raw);
    } catch (err) {
      if (isFallbackEligible(err)) {
        const shop = demoStore.getState().shops.find((s) => s.slug === slug) || demoStore.getCurrentShop();
        const found = mapDemoProducts(shop.id).find((p) => p.id === productId);
        if (found) return found;
      }
      throw err;
    }
  },

  getStorefrontRentalAvailability: async (
    slug: string,
    productId: string,
    params: { pickupAt: string; returnDueAt: string },
    signal?: AbortSignal
  ): Promise<ProductRentalAvailabilityDto> => {
    try {
      return await apiClient.get<ProductRentalAvailabilityDto>(
        `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}/rental-availability`,
        {
          skipAuth: true,
          signal,
          params,
        }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        const state = demoStore.getState();
        const shop = state.shops.find((s) => s.slug === slug) || demoStore.getCurrentShop();
        const product = mapDemoProducts(shop.id).find((p) => p.id === productId);
        if (product) {
          const ms = Math.max(1, new Date(params.returnDueAt).getTime() - new Date(params.pickupAt).getTime());
          const rentalDays = Math.max(1, Math.ceil(ms / (24 * 3600 * 1000)));
          return {
            productId,
            pickupAt: params.pickupAt,
            returnDueAt: params.returnDueAt,
            postReturnBufferHours: 24,
            rentalDays,
            variants: product.variants.map((v) => {
              const basePrice = v.rentalBasePrice || 0;
              const extraDays = Math.max(0, rentalDays - (v.rentalBaseDays || 1));
              const rentalAmount = basePrice + extraDays * (v.rentalExtraDayPrice || 0);
              return {
                variantId: v.id,
                variantSku: v.variantSku,
                sizeLabel: v.sizeLabel,
                colorLabel: v.colorLabel,
                usableQuantity: 3,
                bookedQuantity: 0,
                availableQuantity: 3,
                rentalBasePrice: basePrice,
                rentalBaseDays: v.rentalBaseDays || 1,
                rentalExtraDayPrice: v.rentalExtraDayPrice,
                rentalAmount,
                advanceDepositAmount: Math.round(rentalAmount * 0.3),
                securityDepositAmount: v.securityDepositAmount,
              };
            }),
          };
        }
      }
      throw err;
    }
  },
};
