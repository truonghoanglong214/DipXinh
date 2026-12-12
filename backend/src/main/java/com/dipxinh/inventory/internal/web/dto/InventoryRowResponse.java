package com.dipxinh.inventory.internal.web.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record InventoryRowResponse(
    UUID productId,
    String productSku,
    String productTitle,
    boolean supportsRental,
    boolean supportsSale,
    UUID variantId,
    String variantSku,
    String sizeLabel,
    String colorLabel,
    BigDecimal rentalBasePrice,
    int rentalBaseDays,
    BigDecimal rentalExtraDayPrice,
    BigDecimal securityDepositAmount,
    BigDecimal salePrice,
    RentalStockResponse rentalStock,
    SaleStockResponse saleStock
) {}
