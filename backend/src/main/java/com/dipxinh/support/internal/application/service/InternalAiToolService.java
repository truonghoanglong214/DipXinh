package com.dipxinh.support.internal.application.service;

import com.dipxinh.booking.api.RentalOrderLookupApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.inventory.api.SaleStockApi;
import com.dipxinh.operations.api.FittingQueryApi;
import com.dipxinh.sales.api.SaleOrderLookupApi;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.support.internal.application.dto.InternalAiDtos.*;
import com.dipxinh.support.internal.application.port.out.ShopDiagnosticsQueryPort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class InternalAiToolService {

    private static final int MAX_SEARCH_LIMIT = 10;
    private static final int DEFAULT_SEARCH_LIMIT = 6;
    private static final int MAX_VARIANT_CHECK = 20;

    private final ShopDirectory shopDirectory;
    private final CatalogQueryApi catalogQueryApi;
    private final RentalStockApi rentalStockApi;
    private final SaleStockApi saleStockApi;
    private final FittingQueryApi fittingQueryApi;
    private final RentalOrderLookupApi rentalOrderLookupApi;
    private final SaleOrderLookupApi saleOrderLookupApi;
    private final ShopDiagnosticsQueryPort diagnosticsQueryPort;

    public InternalAiToolService(
        ShopDirectory shopDirectory,
        CatalogQueryApi catalogQueryApi,
        RentalStockApi rentalStockApi,
        SaleStockApi saleStockApi,
        FittingQueryApi fittingQueryApi,
        RentalOrderLookupApi rentalOrderLookupApi,
        SaleOrderLookupApi saleOrderLookupApi,
        ShopDiagnosticsQueryPort diagnosticsQueryPort
    ) {
        this.shopDirectory = shopDirectory;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockApi = rentalStockApi;
        this.saleStockApi = saleStockApi;
        this.fittingQueryApi = fittingQueryApi;
        this.rentalOrderLookupApi = rentalOrderLookupApi;
        this.saleOrderLookupApi = saleOrderLookupApi;
        this.diagnosticsQueryPort = diagnosticsQueryPort;
    }

    @Transactional(readOnly = true)
    public ShopContextResult getShopContext(UUID shopId) {
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);
        return new ShopContextResult(
            shop.id(),
            shop.slug(),
            shop.name(),
            shop.timeZone(),
            shop.businessHours(),
            shop.postReturnBufferHours(),
            shop.lateReturnGraceMinutes(),
            shop.shippingFee(),
            shop.freeShippingThreshold(),
            shop.aiStylistEnabled(),
            shop.aiStylistPersona()
        );
    }

    @Transactional(readOnly = true)
    public List<CatalogSearchProductResult> searchCatalog(UUID shopId, CatalogSearchQuery query) {
        requireShop(shopId);
        String normQuery = normalizeVietnamese(query != null ? query.query() : null);
        String[] tokens = normQuery.isEmpty() ? new String[0] : normQuery.split("\\s+");
        String mode = query != null && query.mode() != null ? query.mode().trim().toUpperCase(Locale.ROOT) : "ANY";
        BigDecimal maxBudget = query != null ? query.maxBudget() : null;
        String normSize = normalizeVietnamese(query != null ? query.size() : null);
        String normColor = normalizeVietnamese(query != null ? query.color() : null);
        int limit = query != null && query.limit() != null
            ? Math.max(1, Math.min(MAX_SEARCH_LIMIT, query.limit()))
            : DEFAULT_SEARCH_LIMIT;

        List<CatalogQueryApi.PublishedProductInfo> products = catalogQueryApi.findPublishedProductsByShop(shopId);
        List<ScoredProduct> scored = new ArrayList<>();

        for (CatalogQueryApi.PublishedProductInfo p : products) {
            if ("RENT".equals(mode) && !p.supportsRental()) {
                continue;
            }
            if ("BUY".equals(mode) && !p.supportsSale()) {
                continue;
            }

            List<CatalogQueryApi.VariantCatalogInfo> matchingVariants = p.variants().stream()
                .filter(v -> normSize.isEmpty() || normalizeVietnamese(v.sizeLabel()).contains(normSize))
                .filter(v -> normColor.isEmpty() || normalizeVietnamese(v.colorLabel()).contains(normColor))
                .filter(v -> matchesBudget(p, v, mode, maxBudget))
                .toList();

            if (matchingVariants.isEmpty()) {
                continue;
            }

            String haystack = buildSearchHaystack(p, matchingVariants);
            int score = 0;
            if (tokens.length > 0) {
                for (String token : tokens) {
                    if (haystack.contains(token)) {
                        score += 2;
                    }
                }
                if (score == 0) {
                    continue;
                }
            } else {
                score = 1;
            }

            scored.add(new ScoredProduct(score, p, matchingVariants));
        }

        scored.sort(Comparator.comparingInt(ScoredProduct::score).reversed());

        List<CatalogSearchProductResult> results = new ArrayList<>();
        for (int i = 0; i < Math.min(limit, scored.size()); i++) {
            ScoredProduct sp = scored.get(i);
            CatalogQueryApi.PublishedProductInfo p = sp.product();
            List<CatalogSearchVariantResult> variants = sp.variants().stream()
                .map(v -> new CatalogSearchVariantResult(
                    v.variantId(),
                    v.sizeLabel(),
                    v.colorLabel(),
                    v.rentalBasePrice(),
                    v.rentalBaseDays(),
                    v.rentalExtraDayPrice(),
                    v.securityDepositAmount(),
                    v.salePrice(),
                    p.supportsRental() ? rentalStockApi.getUsableQuantity(shopId, v.variantId()) : 0,
                    p.supportsSale() ? saleStockApi.getAvailableQuantity(shopId, v.variantId()) : 0
                ))
                .toList();
            String desc = p.description();
            if (desc != null && desc.length() > 300) {
                desc = desc.substring(0, 300);
            }
            results.add(new CatalogSearchProductResult(
                p.productId(),
                p.title(),
                p.categoryName(),
                desc,
                p.supportsRental(),
                p.supportsSale(),
                p.includedAccessories(),
                p.images(),
                variants
            ));
        }
        return results;
    }

    @Transactional(readOnly = true)
    public List<VariantAvailabilityResult> checkAvailability(UUID shopId, AvailabilityCheckCommand cmd) {
        ShopDirectory.ShopOperationalInfo shop = requireShop(shopId);
        if (cmd == null || cmd.variantIds() == null || cmd.variantIds().isEmpty()) {
            return List.of();
        }
        Instant pickupAt = cmd.pickupAt();
        Instant returnDueAt = cmd.returnDueAt();
        boolean hasWindow = pickupAt != null && returnDueAt != null && returnDueAt.isAfter(pickupAt);
        Instant windowEnd = hasWindow ? returnDueAt.plus(shop.postReturnBufferHours(), ChronoUnit.HOURS) : null;
        int rentalDays = hasWindow ? rentalStockApi.calculateRentalDays(pickupAt, returnDueAt) : 1;

        List<VariantAvailabilityResult> results = new ArrayList<>();
        int count = 0;
        for (UUID variantId : cmd.variantIds()) {
            if (variantId == null || count >= MAX_VARIANT_CHECK) {
                continue;
            }
            Optional<CatalogQueryApi.VariantCatalogInfo> vOpt = catalogQueryApi.findVariant(shopId, variantId);
            if (vOpt.isEmpty() || !vOpt.get().isPublished()) {
                continue;
            }
            count++;
            CatalogQueryApi.VariantCatalogInfo v = vOpt.get();
            int usable = v.supportsRental() ? rentalStockApi.getUsableQuantity(shopId, variantId) : 0;
            int booked = (v.supportsRental() && hasWindow)
                ? rentalStockApi.computePeakBookedQuantity(shopId, variantId, pickupAt, windowEnd, shop.postReturnBufferHours())
                : 0;
            int available = Math.max(0, usable - booked);

            BigDecimal unitRental = null;
            BigDecimal unitAdvance = null;
            if (v.supportsRental() && v.rentalBasePrice() != null) {
                RentalStockApi.RentalPriceBreakdown pricing = rentalStockApi.calculateVariantPricing(v, rentalDays, 1);
                unitRental = pricing.unitRentalAmount();
                unitAdvance = pricing.unitAdvanceDeposit();
            }

            int saleAvail = v.supportsSale() ? saleStockApi.getAvailableQuantity(shopId, variantId) : 0;
            results.add(new VariantAvailabilityResult(
                v.variantId(),
                v.productId(),
                v.productTitle(),
                v.sizeLabel(),
                v.colorLabel(),
                v.supportsRental(),
                v.supportsSale(),
                usable,
                booked,
                available,
                rentalDays,
                unitRental,
                unitAdvance,
                v.securityDepositAmount(),
                saleAvail,
                v.salePrice()
            ));
        }
        return results;
    }

    @Transactional(readOnly = true)
    public FittingQueryApi.FittingSlotsDaySnapshot getFittingSlots(UUID shopId, LocalDate date) {
        requireShop(shopId);
        LocalDate target = date != null ? date : LocalDate.now();
        return fittingQueryApi.getSlotsForShop(shopId, target);
    }

    @Transactional(readOnly = true)
    public OrderLookupResult lookupOrder(UUID shopId, String orderCode, String phone) {
        requireShop(shopId);
        var rentalOpt = rentalOrderLookupApi.lookupByCodeAndPhone(shopId, orderCode, phone);
        if (rentalOpt.isPresent()) {
            var r = rentalOpt.get();
            return new OrderLookupResult(
                "RENTAL",
                r.orderCode(),
                r.status(),
                r.holdStage(),
                r.pickupAt(),
                r.returnDueAt(),
                r.rentalAmount(),
                r.advancePaid(),
                r.depositRequired(),
                r.depositCollected(),
                r.depositRefunded(),
                r.itemCount()
            );
        }

        var saleOpt = saleOrderLookupApi.lookupByCodeAndPhone(shopId, orderCode, phone);
        if (saleOpt.isPresent()) {
            var s = saleOpt.get();
            return new OrderLookupResult(
                "SALE",
                s.orderCode(),
                s.status(),
                null,
                s.createdAt(),
                null,
                s.totalAmount(),
                s.paidAmount(),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                s.refundedAmount(),
                s.itemCount()
            );
        }

        throw new ResourceNotFoundException("ORDER_NOT_FOUND", "Không tìm thấy đơn hàng khớp mã đơn và số điện thoại");
    }

    @Transactional(readOnly = true)
    public ShopDiagnosticsQueryPort.ShopDiagnosticsSnapshot getDiagnostics(UUID shopId) {
        requireShop(shopId);
        return diagnosticsQueryPort.fetchDiagnostics(shopId);
    }

    private ShopDirectory.ShopOperationalInfo requireShop(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    private boolean matchesBudget(
        CatalogQueryApi.PublishedProductInfo p,
        CatalogQueryApi.VariantCatalogInfo v,
        String mode,
        BigDecimal maxBudget
    ) {
        if (maxBudget == null || maxBudget.compareTo(BigDecimal.ZERO) <= 0) {
            return true;
        }
        if ("RENT".equals(mode)) {
            return v.rentalBasePrice() != null && v.rentalBasePrice().compareTo(maxBudget) <= 0;
        }
        if ("BUY".equals(mode)) {
            return v.salePrice() != null && v.salePrice().compareTo(maxBudget) <= 0;
        }
        boolean rentalOk = p.supportsRental() && v.rentalBasePrice() != null && v.rentalBasePrice().compareTo(maxBudget) <= 0;
        boolean saleOk = p.supportsSale() && v.salePrice() != null && v.salePrice().compareTo(maxBudget) <= 0;
        return rentalOk || saleOk;
    }

    private String buildSearchHaystack(
        CatalogQueryApi.PublishedProductInfo p,
        List<CatalogQueryApi.VariantCatalogInfo> variants
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(normalizeVietnamese(p.title())).append(' ')
          .append(normalizeVietnamese(p.categoryName())).append(' ')
          .append(normalizeVietnamese(p.description())).append(' ')
          .append(normalizeVietnamese(p.includedAccessories())).append(' ');
        for (var v : variants) {
            sb.append(normalizeVietnamese(v.sizeLabel())).append(' ')
              .append(normalizeVietnamese(v.colorLabel())).append(' ');
        }
        return sb.toString();
    }

    static String normalizeVietnamese(String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(input.trim().toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}+", "").replace('đ', 'd').replace('Đ', 'd');
    }

    private record ScoredProduct(
        int score,
        CatalogQueryApi.PublishedProductInfo product,
        List<CatalogQueryApi.VariantCatalogInfo> variants
    ) {}
}
