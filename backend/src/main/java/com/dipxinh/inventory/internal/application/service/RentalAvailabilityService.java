package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockId;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalStockRepository;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class RentalAvailabilityService implements RentalStockApi {

    private static final BigDecimal ADVANCE_DEPOSIT_RATE = new BigDecimal("0.30");

    public record ProductRentalAvailability(
        UUID productId,
        Instant pickupAt,
        Instant returnDueAt,
        int postReturnBufferHours,
        int rentalDays,
        List<VariantAvailability> variants
    ) {}

    public record VariantAvailability(
        UUID variantId,
        String variantSku,
        String sizeLabel,
        String colorLabel,
        int usableQuantity,
        int bookedQuantity,
        int availableQuantity,
        BigDecimal rentalBasePrice,
        int rentalBaseDays,
        BigDecimal rentalExtraDayPrice,
        BigDecimal rentalAmount,
        BigDecimal advanceDepositAmount,
        BigDecimal securityDepositAmount
    ) {}

    private record SweepEvent(Instant at, int delta) {}

    private final ShopDirectory shopDirectory;
    private final CatalogQueryApi catalogQueryApi;
    private final SpringDataRentalStockRepository rentalStockRepository;
    private final RentalBookingOverlapPort overlapPort;

    public RentalAvailabilityService(
        ShopDirectory shopDirectory,
        CatalogQueryApi catalogQueryApi,
        SpringDataRentalStockRepository rentalStockRepository,
        RentalBookingOverlapPort overlapPort
    ) {
        this.shopDirectory = shopDirectory;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockRepository = rentalStockRepository;
        this.overlapPort = overlapPort;
    }

    @Transactional(readOnly = true)
    public ProductRentalAvailability checkProductAvailability(
        String shopSlug,
        UUID productId,
        Instant pickupAt,
        Instant returnDueAt
    ) {
        if (pickupAt == null || returnDueAt == null || !pickupAt.isBefore(returnDueAt)) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian nhận đồ phải trước thời gian trả đồ");
        }

        ShopDirectory.PublicShopInfo shop = shopDirectory.findActiveStorefrontBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        List<CatalogQueryApi.VariantCatalogInfo> variants = catalogQueryApi.findPublishedVariantsByProduct(shop.id(), productId);
        if (variants.isEmpty()) {
            throw new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm hoặc sản phẩm chưa có biến thể");
        }

        int bufferHours = shop.postReturnBufferHours();
        Instant windowEnd = returnDueAt.plus(bufferHours, ChronoUnit.HOURS);
        int rentalDays = calculateRentalDays(pickupAt, returnDueAt);

        List<VariantAvailability> variantResults = variants.stream()
            .map(v -> buildVariantAvailability(shop.id(), v, pickupAt, windowEnd, bufferHours, rentalDays))
            .toList();

        return new ProductRentalAvailability(
            productId,
            pickupAt,
            returnDueAt,
            bufferHours,
            rentalDays,
            variantResults
        );
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int lockAndGetUsableQuantity(UUID shopId, UUID variantId) {
        rentalStockRepository.ensureRowExists(shopId, variantId);
        return rentalStockRepository.findForUpdate(shopId, variantId)
            .map(s -> Math.max(0, s.getQuantityTotal() - s.getQuantityMaintenance()))
            .orElse(0);
    }

    @Override
    @Transactional(readOnly = true)
    public int computePeakBookedQuantity(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    ) {
        List<RentalBookingOverlapPort.BookedInterval> overlaps = overlapPort.findActiveOverlappingBookings(
            shopId,
            variantId,
            windowStart,
            windowEnd,
            defaultBufferHours
        );
        return computePeakConcurrency(overlaps, windowStart, windowEnd);
    }

    private VariantAvailability buildVariantAvailability(
        UUID shopId,
        CatalogQueryApi.VariantCatalogInfo v,
        Instant windowStart,
        Instant windowEnd,
        int bufferHours,
        int rentalDays
    ) {
        int usableQty = rentalStockRepository.findById(new RentalStockId(shopId, v.variantId()))
            .map(s -> Math.max(0, s.getQuantityTotal() - s.getQuantityMaintenance()))
            .orElse(0);

        int peakBookedQty = computePeakBookedQuantity(shopId, v.variantId(), windowStart, windowEnd, bufferHours);
        int availableQty = Math.max(0, usableQty - peakBookedQty);

        BigDecimal rentalAmount = null;
        BigDecimal advanceDepositAmount = null;
        if (v.rentalBasePrice() != null) {
            RentalPriceBreakdown breakdown = calculateVariantPricing(v, rentalDays, 1);
            rentalAmount = breakdown.unitRentalAmount();
            advanceDepositAmount = breakdown.unitAdvanceDeposit();
        }

        return new VariantAvailability(
            v.variantId(),
            v.variantSku(),
            v.sizeLabel(),
            v.colorLabel(),
            usableQty,
            peakBookedQty,
            availableQty,
            v.rentalBasePrice(),
            v.rentalBaseDays(),
            v.rentalExtraDayPrice(),
            rentalAmount,
            advanceDepositAmount,
            v.securityDepositAmount()
        );
    }

    @Override
    public int calculateRentalDays(Instant pickupAt, Instant returnDueAt) {
        long minutes = Duration.between(pickupAt, returnDueAt).toMinutes();
        if (minutes <= 0) {
            return 1;
        }
        return (int) Math.max(1L, (minutes + 1439L) / 1440L);
    }

    @Override
    public RentalPriceBreakdown calculateVariantPricing(
        CatalogQueryApi.VariantCatalogInfo v,
        int rentalDays,
        int quantity
    ) {
        if (v.rentalBasePrice() == null) {
            throw new BusinessRuleException("VARIANT_NOT_RENTABLE", "Biến thể chưa được cấu hình giá cho thuê");
        }
        int baseDays = Math.max(1, v.rentalBaseDays());
        int extraDays = Math.max(0, rentalDays - baseDays);
        BigDecimal extraDayPrice = v.rentalExtraDayPrice() != null ? v.rentalExtraDayPrice() : BigDecimal.ZERO;
        BigDecimal unitRentalAmount = v.rentalBasePrice()
            .add(extraDayPrice.multiply(BigDecimal.valueOf(extraDays)))
            .setScale(2, RoundingMode.HALF_UP);
        BigDecimal lineRentalTotal = unitRentalAmount
            .multiply(BigDecimal.valueOf(quantity))
            .setScale(2, RoundingMode.HALF_UP);
        BigDecimal unitAdvanceDeposit = unitRentalAmount
            .multiply(ADVANCE_DEPOSIT_RATE)
            .setScale(0, RoundingMode.HALF_UP)
            .setScale(2, RoundingMode.HALF_UP);
        BigDecimal unitDeposit = v.securityDepositAmount() != null ? v.securityDepositAmount() : BigDecimal.ZERO;
        BigDecimal lineDepositTotal = unitDeposit
            .multiply(BigDecimal.valueOf(quantity))
            .setScale(2, RoundingMode.HALF_UP);
        return new RentalPriceBreakdown(
            rentalDays,
            unitRentalAmount,
            lineRentalTotal,
            unitAdvanceDeposit,
            lineDepositTotal
        );
    }

    private int computePeakConcurrency(
        List<RentalBookingOverlapPort.BookedInterval> intervals,
        Instant windowStart,
        Instant windowEnd
    ) {
        if (intervals.isEmpty()) {
            return 0;
        }

        List<SweepEvent> events = new ArrayList<>(intervals.size() * 2);
        for (var interval : intervals) {
            Instant start = interval.startAt().isBefore(windowStart) ? windowStart : interval.startAt();
            Instant end = interval.endAt().isAfter(windowEnd) ? windowEnd : interval.endAt();
            if (start.isBefore(end) && interval.quantity() > 0) {
                events.add(new SweepEvent(start, interval.quantity()));
                events.add(new SweepEvent(end, -interval.quantity()));
            }
        }

        // Process negative deltas before positive deltas at equal timestamps for half-open [start, end)
        events.sort(Comparator.comparing(SweepEvent::at).thenComparingInt(SweepEvent::delta));

        int running = 0;
        int peak = 0;
        for (SweepEvent event : events) {
            running += event.delta();
            if (running > peak) {
                peak = running;
            }
        }
        return peak;
    }
}
