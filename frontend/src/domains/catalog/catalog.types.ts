export interface CategoryDto {
  id: string;
  shopId: string;
  parentId?: string | null;
  name: string;
}

export interface AccessoryTemplate {
  name: string;
  qty: number;
}

export interface RentalStockDto {
  shopId: string;
  variantId: string;
  quantityTotal: number;
  quantityMaintenance: number;
  usableQuantity: number;
}

export interface SaleStockDto {
  shopId: string;
  variantId: string;
  quantityOnHand: number;
  quantityReserved: number;
  availableQuantity: number;
}

export interface ProductVariantDto {
  id: string;
  variantSku: string;
  sizeLabel: string;
  colorLabel: string;
  garmentMeasurements?: string;
  rentalBasePrice: number | null;
  rentalBaseDays: number;
  rentalExtraDayPrice: number | null;
  securityDepositAmount: number;
  salePrice: number | null;
  compareAtSalePrice?: number | null;
}

export interface ProductDto {
  id: string;
  shopId: string;
  categoryId?: string | null;
  sku: string;
  title: string;
  description?: string;
  supportsRental: boolean;
  supportsSale: boolean;
  isPublished: boolean;
  includedAccessories: AccessoryTemplate[];
  images: string[];
  createdAt: string;
  variants: ProductVariantDto[];
}

export interface InventoryRowDto {
  productId: string;
  productSku: string;
  productTitle: string;
  supportsRental: boolean;
  supportsSale: boolean;
  variantId: string;
  variantSku: string;
  sizeLabel: string;
  colorLabel: string;
  rentalBasePrice: number | null;
  rentalBaseDays: number;
  rentalExtraDayPrice: number | null;
  securityDepositAmount: number;
  salePrice: number | null;
  rentalStock: RentalStockDto;
  saleStock: SaleStockDto;
}

export interface InventoryMovementDto {
  id: string;
  shopId: string;
  variantId: string;
  stockType: 'RENTAL' | 'SALE' | string;
  movementType: string;
  quantityDelta: number;
  reason?: string;
  actorUserId?: string;
  createdAt: string;
}

export interface VariantRentalAvailabilityDto {
  variantId: string;
  variantSku: string;
  sizeLabel: string;
  colorLabel: string;
  usableQuantity: number;
  bookedQuantity: number;
  availableQuantity: number;
  rentalBasePrice: number | null;
  rentalBaseDays: number;
  rentalExtraDayPrice: number | null;
  rentalAmount: number | null;
  advanceDepositAmount: number | null;
  securityDepositAmount: number;
}

export interface ProductRentalAvailabilityDto {
  productId: string;
  pickupAt: string;
  returnDueAt: string;
  postReturnBufferHours: number;
  rentalDays: number;
  variants: VariantRentalAvailabilityDto[];
}

export interface CreateVariantPayload {
  variantSku: string;
  sizeLabel?: string;
  colorLabel?: string;
  garmentMeasurements?: string;
  rentalBasePrice?: number | null;
  rentalBaseDays?: number;
  rentalExtraDayPrice?: number | null;
  securityDepositAmount?: number;
  salePrice?: number | null;
  compareAtSalePrice?: number | null;
}

export interface SaveProductPayload {
  categoryId?: string | null;
  sku?: string;
  title: string;
  description?: string;
  supportsRental: boolean;
  supportsSale: boolean;
  isPublished: boolean;
  includedAccessories: AccessoryTemplate[];
  images: string[];
  variants?: CreateVariantPayload[];
}
