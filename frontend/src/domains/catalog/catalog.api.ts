import { apiClient } from '@/shared/http';
import type {
  AccessoryTemplate,
  CategoryDto,
  CreateVariantPayload,
  ProductDto,
  ProductRentalAvailabilityDto,
  ProductRentalCalendarDto,
  ProductVariantDto,
  SaveProductPayload,
} from './catalog.types';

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
      typeof item === 'string'
        ? { name: item, qty: 1 }
        : { name: item.name, qty: Math.max(1, item.qty || 1) }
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
  if (Array.isArray(raw)) return raw.filter((s): s is string => typeof s === 'string' && s.trim().length > 0);
  try {
    const parsed = JSON.parse(raw);
    if (!Array.isArray(parsed)) return [];
    return parsed.filter((s): s is string => typeof s === 'string' && s.trim().length > 0);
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
    description: raw.description || '',
    supportsRental: raw.supportsRental,
    supportsSale: raw.supportsSale,
    isPublished: raw.isPublished,
    includedAccessories: parseAccessoriesJson(raw.includedAccessories),
    images: parseImagesJson(raw.images),
    createdAt: raw.createdAt,
    variants: raw.variants || [],
  };
}

export const catalogApi = {
  listCategories: async (shopId: string): Promise<CategoryDto[]> => {
    return apiClient.get<CategoryDto[]>(`/v1/shops/${encodeURIComponent(shopId)}/categories`);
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
  },

  getProduct: async (shopId: string, productId: string): Promise<ProductDto> => {
    const raw = await apiClient.get<BackendProductDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}`
    );
    return mapProduct(raw);
  },

  archiveProduct: async (shopId: string, productId: string): Promise<void> => {
    await apiClient.delete(
      `/v1/shops/${encodeURIComponent(shopId)}/products/${encodeURIComponent(productId)}`
    );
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
    const data = await apiClient.upload<{ url: string }>(
      `/v1/shops/${encodeURIComponent(shopId)}/media/upload`,
      formData
    );
    return data.url;
  },

  getStorefrontCategories: async (slug: string): Promise<CategoryDto[]> => {
    return apiClient.get<CategoryDto[]>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/categories`,
      { skipAuth: true }
    );
  },

  getStorefrontProducts: async (
    slug: string,
    filter?: { categoryId?: string; mode?: 'RENTAL' | 'SALE'; search?: string }
  ): Promise<ProductDto[]> => {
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
  },

  getStorefrontProductDetail: async (slug: string, productId: string): Promise<ProductDto> => {
    const raw = await apiClient.get<BackendProductDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}`,
      { skipAuth: true }
    );
    return mapProduct(raw);
  },

  getStorefrontRentalAvailability: async (
    slug: string,
    productId: string,
    params: { pickupAt: string; returnDueAt: string },
    signal?: AbortSignal
  ): Promise<ProductRentalAvailabilityDto> => {
    return apiClient.get<ProductRentalAvailabilityDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}/rental-availability`,
      {
        skipAuth: true,
        signal,
        params,
      }
    );
  },

  getRentalCalendar: async (
    slug: string,
    productId: string,
    params?: { from?: string; to?: string },
    signal?: AbortSignal
  ): Promise<ProductRentalCalendarDto> => {
    return apiClient.get<ProductRentalCalendarDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}/rental-calendar`,
      {
        skipAuth: true,
        signal,
        params,
      }
    );
  },

  getStorefrontSaleAvailability: async (
    slug: string,
    productId: string,
    signal?: AbortSignal
  ): Promise<import('./catalog.types').ProductSaleAvailabilityDto> => {
    return apiClient.get<import('./catalog.types').ProductSaleAvailabilityDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/products/${encodeURIComponent(productId)}/sale-availability`,
      {
        skipAuth: true,
        signal,
      }
    );
  },
};
