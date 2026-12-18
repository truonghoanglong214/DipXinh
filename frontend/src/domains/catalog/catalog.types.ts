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
  movementType: string;
  quantityDelta: number;
  reason?: string;
  actorUserId?: string;
  recordedAt: string;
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

export type RentalUnitCondition =
  | 'READY'
  | 'OUT'
  | 'CLEANING'
  | 'ALTERATION'
  | 'MAINTENANCE'
  | 'OUT_OF_SERVICE';

export interface RentalUnitDto {
  id: string;
  shopId: string;
  variantId: string;
  productTitle: string;
  variantSku: string;
  sizeLabel?: string | null;
  colorLabel?: string | null;
  unitCode: string;
  qrToken: string;
  physicalCondition: RentalUnitCondition;
  actualReadyAt?: string | null;
  activeOrderId?: string | null;
  activeOrderCode?: string | null;
  activeCustomerName?: string | null;
  activePickupAt?: string | null;
  activeReturnDueAt?: string | null;
}

export interface UnitBusyBlockDto {
  type: 'OUT' | 'CLEANING' | 'MAINTENANCE' | 'ALTERATION' | 'OUT_OF_SERVICE' | string;
  startAt: string;
  endAt: string;
  orderId?: string | null;
  orderCode?: string | null;
  customerName?: string | null;
}

export interface RentalUnitScheduleRowDto {
  unitId: string;
  variantId: string;
  productTitle: string;
  variantSku: string;
  sizeLabel?: string | null;
  colorLabel?: string | null;
  unitCode: string;
  physicalCondition: RentalUnitCondition;
  actualReadyAt?: string | null;
  activeOrderId?: string | null;
  activeOrderCode?: string | null;
  activeCustomerName?: string | null;
  activePickupAt?: string | null;
  activeReturnDueAt?: string | null;
  busyBlocks: UnitBusyBlockDto[];
}

export interface RentalUnitScheduleResponseDto {
  from: string;
  to: string;
  units: RentalUnitScheduleRowDto[];
}

export interface StorefrontDayAvailabilityDto {
  date: string;
  availableQuantity: number;
  bookedQuantity: number;
}

export interface StorefrontVariantCalendarDto {
  variantId: string;
  usableQuantity: number;
  days: StorefrontDayAvailabilityDto[];
}

export interface ProductRentalCalendarDto {
  productId: string;
  from: string;
  to: string;
  variants: StorefrontVariantCalendarDto[];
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

export interface VariantSaleAvailabilityDto {
  variantId: string;
  availableQuantity: number;
  inStock: boolean;
}

export interface ProductSaleAvailabilityDto {
  productId: string;
  variants: VariantSaleAvailabilityDto[];
}
