package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.inventory.api.RentalStockApi;
import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalOrderUnitAssignmentEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockId;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalUnitEntity;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalStockRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitAssignmentRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitRepository;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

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

    public record ProductRentalCalendar(
        UUID productId,
        Instant from,
        Instant to,
        List<VariantCalendar> variants
    ) {}

    public record VariantCalendar(
        UUID variantId,
        int usableQuantity,
        List<DayAvailability> days
    ) {}

    public record DayAvailability(
        String date,
        int availableQuantity,
        int bookedQuantity
    ) {}

    private record SweepEvent(Instant at, int delta) {}

    private final ShopDirectory shopDirectory;
    private final CatalogQueryApi catalogQueryApi;
    private final SpringDataRentalStockRepository rentalStockRepository;
    private final SpringDataRentalUnitRepository unitRepository;
    private final SpringDataRentalUnitAssignmentRepository assignmentRepository;
    private final RentalUnitService rentalUnitService;
    private final RentalBookingOverlapPort overlapPort;
    private final ShopNotificationApi shopNotificationApi;
    private final Clock clock;

    public RentalAvailabilityService(
        ShopDirectory shopDirectory,
        CatalogQueryApi catalogQueryApi,
        SpringDataRentalStockRepository rentalStockRepository,
        SpringDataRentalUnitRepository unitRepository,
        SpringDataRentalUnitAssignmentRepository assignmentRepository,
        RentalUnitService rentalUnitService,
        RentalBookingOverlapPort overlapPort,
        ShopNotificationApi shopNotificationApi,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.catalogQueryApi = catalogQueryApi;
        this.rentalStockRepository = rentalStockRepository;
        this.unitRepository = unitRepository;
        this.assignmentRepository = assignmentRepository;
        this.rentalUnitService = rentalUnitService;
        this.overlapPort = overlapPort;
        this.shopNotificationApi = shopNotificationApi;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ProductRentalAvailability checkProductAvailability(
        String shopSlug,
        UUID productId,
        Instant pickupAt,
        Instant returnDueAt
    ) {
        Instant now = Instant.now(clock);
        if (pickupAt == null || returnDueAt == null || !pickupAt.isBefore(returnDueAt)) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian nhận đồ phải trước thời gian trả đồ");
        }
        if (pickupAt.isBefore(now.minusSeconds(60))) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian nhận đồ không được nằm trong quá khứ");
        }
        if (Duration.between(pickupAt, returnDueAt).toDays() > 90) {
            throw new BusinessRuleException("INVALID_RENTAL_WINDOW", "Thời gian thuê tối đa là 90 ngày");
        }

        ShopDirectory.PublicShopInfo shop = shopDirectory.findActiveStorefrontBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        List<CatalogQueryApi.VariantCatalogInfo> variants = catalogQueryApi.findPublishedVariantsByProduct(shop.id(), productId);
        if (variants.isEmpty()) {
            throw new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm hoặc sản phẩm chưa có biến thể");
        }
        if (variants.stream().noneMatch(CatalogQueryApi.VariantCatalogInfo::supportsRental)) {
            throw new BusinessRuleException("PRODUCT_NOT_RENTABLE", "Sản phẩm này hiện không hỗ trợ cho thuê");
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

    @Transactional(readOnly = true)
    public ProductRentalCalendar getProductRentalCalendar(
        String shopSlug,
        UUID productId,
        Instant from,
        Instant to
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Cửa hàng không tồn tại hoặc đang tạm đóng"));

        List<CatalogQueryApi.VariantCatalogInfo> variants = catalogQueryApi.findPublishedVariantsByProduct(shop.id(), productId);
        if (variants.isEmpty()) {
            throw new ResourceNotFoundException("PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm cho thuê");
        }

        Instant now = Instant.now(clock);
        java.time.ZoneId zone = java.time.ZoneId.of(shop.timeZone() != null && !shop.timeZone().isBlank() ? shop.timeZone() : "Asia/Ho_Chi_Minh");
        java.time.LocalDate startDate = from != null ? from.atZone(zone).toLocalDate() : now.atZone(zone).toLocalDate();
        java.time.LocalDate endDate = to != null ? to.atZone(zone).toLocalDate() : startDate.plusDays(13);
        long dayCount = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1;
        if (dayCount < 1 || dayCount > 31) {
            dayCount = 14;
            endDate = startDate.plusDays(13);
        }

        int bufferHours = Math.max(0, shop.postReturnBufferHours());
        Instant rangeStart = startDate.atStartOfDay(zone).toInstant();
        Instant rangeEnd = endDate.plusDays(1).atStartOfDay(zone).toInstant();

        List<VariantCalendar> variantCalendars = new ArrayList<>();
        for (CatalogQueryApi.VariantCatalogInfo v : variants) {
            if (v.rentalBasePrice() == null) {
                continue;
            }
            int usableQty = rentalStockRepository.findById(new RentalStockId(shop.id(), v.variantId()))
                .map(s -> Math.max(0, s.getQuantityTotal() - s.getQuantityMaintenance()))
                .orElse(0);

            List<RentalBookingOverlapPort.BookedInterval> intervals = overlapPort.findActiveOverlappingBookings(
                shop.id(),
                v.variantId(),
                rangeStart,
                rangeEnd,
                bufferHours
            );

            List<DayAvailability> days = new ArrayList<>();
            for (int i = 0; i < dayCount; i++) {
                java.time.LocalDate d = startDate.plusDays(i);
                Instant dayStart = d.atStartOfDay(zone).toInstant();
                Instant dayEnd = d.plusDays(1).atStartOfDay(zone).toInstant();
                int booked = computePeakConcurrency(intervals, dayStart, dayEnd);
                int avail = Math.max(0, usableQty - booked);
                days.add(new DayAvailability(d.toString(), avail, booked));
            }
            variantCalendars.add(new VariantCalendar(v.variantId(), usableQty, days));
        }

        return new ProductRentalCalendar(productId, rangeStart, rangeEnd, variantCalendars);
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
    @Transactional(readOnly = true)
    public int getUsableQuantity(UUID shopId, UUID variantId) {
        return rentalStockRepository.findById(new RentalStockId(shopId, variantId))
            .map(s -> Math.max(0, s.getQuantityTotal() - s.getQuantityMaintenance()))
            .orElse(0);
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
        BigDecimal unitAdvanceDeposit = lineRentalTotal
            .multiply(ADVANCE_DEPOSIT_RATE)
            .divide(BigDecimal.valueOf(Math.max(1, quantity)), 0, RoundingMode.HALF_UP)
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

    public static int computePeakConcurrency(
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

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void assignUnitsForHandover(
        UUID shopId,
        UUID orderId,
        UUID actorUserId,
        List<ItemUnitAssignmentCommand> items
    ) {
        if (items == null || items.isEmpty()) {
            return;
        }
        Instant now = Instant.now(clock);
        rentalUnitService.releaseExpiredCleaningUnits(shopId, now);
        Set<UUID> usedInThisOrder = new HashSet<>();

        for (ItemUnitAssignmentCommand item : items) {
            if (item.quantity() <= 0) {
                continue;
            }
            List<RentalUnitEntity> chosenUnits;
            if (item.rentalUnitIds() != null && !item.rentalUnitIds().isEmpty()) {
                List<UUID> requestedIds = item.rentalUnitIds().stream().distinct().toList();
                if (requestedIds.size() != item.quantity()) {
                    throw new BusinessRuleException(
                        "INVALID_UNIT_SELECTION",
                        "Cần chọn đúng " + item.quantity() + " chiếc phân biệt cho sản phẩm giao."
                    );
                }
                List<RentalUnitEntity> locked = unitRepository.findAllActiveByIdsForUpdate(shopId, requestedIds);
                if (locked.size() != requestedIds.size()) {
                    throw new ResourceNotFoundException("RENTAL_UNIT_NOT_FOUND", "Một hoặc nhiều chiếc đã chọn không tồn tại.");
                }
                for (RentalUnitEntity u : locked) {
                    if (!u.getVariantId().equals(item.variantId())) {
                        throw new BusinessRuleException("UNIT_VARIANT_MISMATCH", "Chiếc " + u.getUnitCode() + " không thuộc biến thể trong đơn.");
                    }
                    if (!usedInThisOrder.add(u.getId())
                        || u.getPhysicalCondition() != RentalUnitCondition.READY
                        || assignmentRepository.existsByShopIdAndRentalUnitIdAndReleasedAtIsNull(shopId, u.getId())) {
                        throw new ConflictException(
                            "UNIT_NOT_AVAILABLE",
                            "Chiếc " + u.getUnitCode() + " hiện không ở trạng thái Sẵn sàng để giao."
                        );
                    }
                }
                chosenUnits = locked;
            } else {
                List<RentalUnitEntity> variantUnits = unitRepository.findAllActiveByVariantForUpdate(shopId, item.variantId());
                chosenUnits = new ArrayList<>();
                for (RentalUnitEntity u : variantUnits) {
                    if (chosenUnits.size() >= item.quantity()) {
                        break;
                    }
                    if (u.getPhysicalCondition() == RentalUnitCondition.READY
                        && !usedInThisOrder.contains(u.getId())
                        && !assignmentRepository.existsByShopIdAndRentalUnitIdAndReleasedAtIsNull(shopId, u.getId())) {
                        usedInThisOrder.add(u.getId());
                        chosenUnits.add(u);
                    }
                }
                if (chosenUnits.size() < item.quantity()) {
                    throw new ConflictException(
                        "INSUFFICIENT_READY_UNITS",
                        "Không đủ chiếc ở trạng thái Sẵn sàng (cần " + item.quantity() + ", chỉ có " + chosenUnits.size() + ")."
                    );
                }
            }

            for (RentalUnitEntity u : chosenUnits) {
                u.updateCondition(RentalUnitCondition.OUT, null);
                unitRepository.save(u);
                assignmentRepository.save(new RentalOrderUnitAssignmentEntity(
                    shopId,
                    orderId,
                    item.orderItemId(),
                    item.variantId(),
                    u.getId(),
                    now,
                    actorUserId
                ));
            }
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean releaseUnitsOnReturn(
        UUID shopId,
        UUID orderId,
        Instant readyAt,
        List<UnitReturnOutcome> outcomes
    ) {
        List<RentalOrderUnitAssignmentEntity> activeAssignments =
            assignmentRepository.findAllByShopIdAndOrderIdAndReleasedAtIsNull(shopId, orderId);
        if (activeAssignments.isEmpty()) {
            return false;
        }

        Map<UUID, UnitReturnOutcome> outcomeByUnit = outcomes == null
            ? Map.of()
            : outcomes.stream()
                .filter(o -> o.rentalUnitId() != null)
                .collect(Collectors.toMap(UnitReturnOutcome::rentalUnitId, o -> o, (a, b) -> b));

        Instant now = Instant.now(clock);
        Set<UUID> touchedVariants = new HashSet<>();
        Set<UUID> degradedVariants = new HashSet<>();
        boolean anyCleaning = false;

        for (RentalOrderUnitAssignmentEntity assignment : activeAssignments) {
            UnitReturnOutcome outcome = outcomeByUnit.get(assignment.getRentalUnitId());
            RentalUnitCondition targetCondition = RentalUnitCondition.CLEANING;
            if (outcome != null && outcome.returnCondition() != null && !outcome.returnCondition().isBlank()) {
                try {
                    targetCondition = RentalUnitCondition.valueOf(outcome.returnCondition().trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    throw new BusinessRuleException("INVALID_RETURN_CONDITION", "Trạng thái trả đồ không hợp lệ: " + outcome.returnCondition());
                }
                if (targetCondition == RentalUnitCondition.OUT) {
                    throw new BusinessRuleException("INVALID_RETURN_CONDITION", "Không thể giữ trạng thái Đang cho thuê khi đã trả đồ");
                }
            }

            if (targetCondition == RentalUnitCondition.CLEANING) {
                anyCleaning = true;
            }

            RentalUnitEntity unit = unitRepository.findActiveForUpdate(shopId, assignment.getRentalUnitId()).orElse(null);
            if (unit != null) {
                Instant unitReadyAt = targetCondition == RentalUnitCondition.CLEANING ? readyAt : null;
                unit.updateCondition(targetCondition, unitReadyAt);
                unitRepository.save(unit);
                touchedVariants.add(unit.getVariantId());
                if (targetCondition.countsAsMaintenance()) {
                    degradedVariants.add(unit.getVariantId());
                }
            }

            assignment.release(now, targetCondition.name(), outcome != null ? outcome.notes() : null);
            assignmentRepository.save(assignment);
        }

        for (UUID variantId : touchedVariants) {
            rentalUnitService.syncVariantRentalStock(shopId, variantId);
        }
        int bufferHours = shopDirectory.findOperationalInfoByShopId(shopId)
            .map(ShopDirectory.ShopOperationalInfo::postReturnBufferHours)
            .orElse(24);
        for (UUID variantId : degradedVariants) {
            detectAndNotifyOverbookingRisk(shopId, variantId, now, bufferHours);
        }
        return anyCleaning;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void releaseOrderUnitsFromCleaning(UUID shopId, UUID orderId) {
        List<RentalOrderUnitAssignmentEntity> assignments =
            assignmentRepository.findAllByShopIdAndOrderIdIn(shopId, List.of(orderId));
        if (assignments.isEmpty()) {
            return;
        }
        Set<UUID> touchedVariants = new HashSet<>();
        for (RentalOrderUnitAssignmentEntity assignment : assignments) {
            Optional<RentalOrderUnitAssignmentEntity> latest =
                assignmentRepository.findFirstByShopIdAndRentalUnitIdOrderByAssignedAtDesc(
                    shopId,
                    assignment.getRentalUnitId()
                );
            if (latest.isEmpty() || !orderId.equals(latest.get().getOrderId())) {
                continue;
            }
            RentalUnitEntity unit = unitRepository.findActiveForUpdate(shopId, assignment.getRentalUnitId()).orElse(null);
            if (unit != null && unit.getPhysicalCondition() == RentalUnitCondition.CLEANING) {
                unit.updateCondition(RentalUnitCondition.READY, null);
                unitRepository.save(unit);
                touchedVariants.add(unit.getVariantId());
            }
        }
        for (UUID variantId : touchedVariants) {
            rentalUnitService.syncVariantRentalStock(shopId, variantId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<AssignedUnitInfo>> findAssignedUnitsByOrder(UUID shopId, UUID orderId) {
        List<RentalOrderUnitAssignmentEntity> assignments =
            assignmentRepository.findAllByShopIdAndOrderIdIn(shopId, List.of(orderId));
        if (assignments.isEmpty()) {
            return Map.of();
        }
        List<UUID> unitIds = assignments.stream()
            .map(RentalOrderUnitAssignmentEntity::getRentalUnitId)
            .distinct()
            .toList();
        Map<UUID, RentalUnitEntity> unitsById = unitRepository.findAllById(unitIds).stream()
            .collect(Collectors.toMap(RentalUnitEntity::getId, u -> u, (a, b) -> a));

        Map<UUID, List<AssignedUnitInfo>> result = new HashMap<>();
        for (RentalOrderUnitAssignmentEntity a : assignments) {
            RentalUnitEntity u = unitsById.get(a.getRentalUnitId());
            if (u == null) continue;
            result.computeIfAbsent(a.getOrderItemId(), k -> new ArrayList<>())
                .add(new AssignedUnitInfo(
                    u.getId(),
                    u.getUnitCode(),
                    u.getPhysicalCondition().name(),
                    a.getReturnCondition()
                ));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Map<UUID, List<AssignedUnitInfo>>> findAssignedUnitsByOrders(UUID shopId, List<UUID> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        List<RentalOrderUnitAssignmentEntity> assignments =
            assignmentRepository.findAllByShopIdAndOrderIdIn(shopId, orderIds);
        if (assignments.isEmpty()) {
            return Map.of();
        }
        List<UUID> unitIds = assignments.stream()
            .map(RentalOrderUnitAssignmentEntity::getRentalUnitId)
            .distinct()
            .toList();
        Map<UUID, RentalUnitEntity> unitsById = unitRepository.findAllById(unitIds).stream()
            .collect(Collectors.toMap(RentalUnitEntity::getId, u -> u, (a, b) -> a));

        Map<UUID, Map<UUID, List<AssignedUnitInfo>>> result = new HashMap<>();
        for (RentalOrderUnitAssignmentEntity a : assignments) {
            RentalUnitEntity u = unitsById.get(a.getRentalUnitId());
            if (u == null) continue;
            result.computeIfAbsent(a.getOrderId(), k -> new HashMap<>())
                .computeIfAbsent(a.getOrderItemId(), k -> new ArrayList<>())
                .add(new AssignedUnitInfo(
                    u.getId(),
                    u.getUnitCode(),
                    u.getPhysicalCondition().name(),
                    a.getReturnCondition()
                ));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findConflictingConfirmedOrderCodes(
        UUID shopId,
        UUID variantId,
        Instant windowStart,
        Instant windowEnd,
        int defaultBufferHours
    ) {
        int usableQty = getUsableQuantity(shopId, variantId);
        List<RentalBookingOverlapPort.ConfirmedBookingSlot> confirmed = overlapPort.findUpcomingConfirmedBookings(
            shopId, variantId, windowStart, windowEnd, defaultBufferHours
        );
        if (confirmed.isEmpty()) {
            return List.of();
        }
        List<RentalBookingOverlapPort.BookedInterval> allOverlaps = overlapPort.findActiveOverlappingBookings(
            shopId, variantId, windowStart, windowEnd, defaultBufferHours
        );
        List<String> conflicting = new ArrayList<>();
        for (RentalBookingOverlapPort.ConfirmedBookingSlot slot : confirmed) {
            int peakBooked = computePeakConcurrency(allOverlaps, slot.startAt(), slot.endAt());
            if (peakBooked > usableQty) {
                conflicting.add(slot.publicCode());
            }
        }
        return conflicting.stream().distinct().toList();
    }

    public List<String> detectAndNotifyOverbookingRisk(
        UUID shopId,
        UUID variantId,
        Instant now,
        int defaultBufferHours
    ) {
        Instant windowEnd = now.plus(30, ChronoUnit.DAYS);
        int usableQty = getUsableQuantity(shopId, variantId);
        List<String> conflictingCodes = findConflictingConfirmedOrderCodes(
            shopId, variantId, now, windowEnd, defaultBufferHours
        );
        if (conflictingCodes.isEmpty()) {
            return List.of();
        }
        String shopSlug = shopDirectory.findOperationalInfoByShopId(shopId)
            .map(ShopDirectory.ShopOperationalInfo::slug)
            .orElse("");
        String codesLabel = String.join(", ", conflictingCodes);
        shopNotificationApi.notifyShopStaff(
            shopId,
            "RENTAL_OVERBOOKING_RISK",
            variantId,
            Map.of(
                "title", "Cảnh báo thiếu đồ cho đơn đã xác nhận",
                "message", "Số chiếc khả dụng giảm còn " + usableQty + ", có nguy cơ thiếu đồ cho đơn: " + codesLabel + ".",
                "variantId", variantId.toString(),
                "usableQty", usableQty,
                "affectedOrders", codesLabel,
                "targetPath", shopSlug.isBlank() ? "" : "/dashboard/" + shopSlug + "/orders"
            )
        );
        return conflictingCodes;
    }
}
