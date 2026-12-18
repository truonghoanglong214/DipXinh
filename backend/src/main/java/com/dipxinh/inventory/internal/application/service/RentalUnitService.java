package com.dipxinh.inventory.internal.application.service;

import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.inventory.internal.application.port.out.RentalBookingOverlapPort;
import com.dipxinh.inventory.internal.domain.RentalUnitCondition;
import com.dipxinh.inventory.internal.infrastructure.entity.InventoryMovementEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalOrderUnitAssignmentEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalStockEntity;
import com.dipxinh.inventory.internal.infrastructure.entity.RentalUnitEntity;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataInventoryMovementRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalStockRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitAssignmentRepository;
import com.dipxinh.inventory.internal.infrastructure.repository.SpringDataRentalUnitRepository;
import com.dipxinh.inventory.internal.web.dto.RentalUnitResponse;
import com.dipxinh.inventory.internal.web.dto.RentalUnitScheduleResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RentalUnitService {

    private record ActiveOrderBrief(
        UUID orderId,
        String publicCode,
        String customerName,
        Instant pickupAt,
        Instant returnDueAt
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopDirectory shopDirectory;
    private final CatalogQueryApi catalogQueryApi;
    private final SpringDataRentalUnitRepository unitRepository;
    private final SpringDataRentalUnitAssignmentRepository assignmentRepository;
    private final SpringDataRentalStockRepository rentalStockRepository;
    private final SpringDataInventoryMovementRepository movementRepository;
    private final RentalBookingOverlapPort overlapPort;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public RentalUnitService(
        TenantGuard tenantGuard,
        ShopDirectory shopDirectory,
        CatalogQueryApi catalogQueryApi,
        SpringDataRentalUnitRepository unitRepository,
        SpringDataRentalUnitAssignmentRepository assignmentRepository,
        SpringDataRentalStockRepository rentalStockRepository,
        SpringDataInventoryMovementRepository movementRepository,
        RentalBookingOverlapPort overlapPort,
        JdbcTemplate jdbcTemplate,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopDirectory = shopDirectory;
        this.catalogQueryApi = catalogQueryApi;
        this.unitRepository = unitRepository;
        this.assignmentRepository = assignmentRepository;
        this.rentalStockRepository = rentalStockRepository;
        this.movementRepository = movementRepository;
        this.overlapPort = overlapPort;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Transactional
    public int releaseExpiredCleaningUnits(UUID shopId, Instant now) {
        return jdbcTemplate.update(
            """
            UPDATE rental_units
            SET physical_condition = 'READY',
                actual_ready_at = NULL
            WHERE shop_id = ?
              AND is_retired = false
              AND physical_condition = 'CLEANING'
              AND actual_ready_at IS NOT NULL
              AND actual_ready_at <= ?
            """,
            shopId,
            java.sql.Timestamp.from(now)
        );
    }

    @Transactional
    public int releaseAllExpiredCleaningUnits(Instant now) {
        return jdbcTemplate.update(
            """
            UPDATE rental_units
            SET physical_condition = 'READY',
                actual_ready_at = NULL
            WHERE is_retired = false
              AND physical_condition = 'CLEANING'
              AND actual_ready_at IS NOT NULL
              AND actual_ready_at <= ?
            """,
            java.sql.Timestamp.from(now)
        );
    }

    @Transactional
    public List<RentalUnitResponse> listUnits(
        UUID shopId,
        UUID actorUserId,
        UUID variantId,
        RentalUnitCondition condition
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        releaseExpiredCleaningUnits(shopId, Instant.now(clock));

        List<RentalUnitEntity> units = variantId != null
            ? unitRepository.findAllByShopIdAndVariantIdAndRetiredFalseOrderByUnitCodeAsc(shopId, variantId)
            : unitRepository.findAllByShopIdAndRetiredFalseOrderByUnitCodeAsc(shopId);

        if (condition != null) {
            units = units.stream()
                .filter(u -> u.getPhysicalCondition() == condition)
                .toList();
        }
        if (units.isEmpty()) {
            return List.of();
        }

        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantsById = catalogQueryApi.findAllVariantsByShop(shopId)
            .stream()
            .collect(Collectors.toMap(CatalogQueryApi.VariantCatalogInfo::variantId, v -> v, (a, b) -> a));

        Map<UUID, RentalOrderUnitAssignmentEntity> activeAssignmentByUnit = assignmentRepository
            .findAllByShopIdAndReleasedAtIsNull(shopId)
            .stream()
            .collect(Collectors.toMap(RentalOrderUnitAssignmentEntity::getRentalUnitId, a -> a, (a, b) -> a));

        Set<UUID> activeOrderIds = activeAssignmentByUnit.values().stream()
            .map(RentalOrderUnitAssignmentEntity::getOrderId)
            .collect(Collectors.toSet());

        Map<UUID, ActiveOrderBrief> orderBriefById = loadActiveOrderBriefs(shopId, activeOrderIds);

        return units.stream().map(u -> {
            CatalogQueryApi.VariantCatalogInfo v = variantsById.get(u.getVariantId());
            RentalOrderUnitAssignmentEntity active = activeAssignmentByUnit.get(u.getId());
            ActiveOrderBrief brief = active != null ? orderBriefById.get(active.getOrderId()) : null;
            return new RentalUnitResponse(
                u.getId(),
                u.getShopId(),
                u.getVariantId(),
                v != null ? v.productTitle() : "Sản phẩm",
                v != null ? v.variantSku() : "",
                v != null ? v.sizeLabel() : null,
                v != null ? v.colorLabel() : null,
                u.getUnitCode(),
                u.getQrToken(),
                u.getPhysicalCondition(),
                u.getActualReadyAt(),
                brief != null ? brief.orderId() : null,
                brief != null ? brief.publicCode() : null,
                brief != null ? brief.customerName() : null,
                brief != null ? brief.pickupAt() : null,
                brief != null ? brief.returnDueAt() : null
            );
        }).toList();
    }

    @Transactional
    public RentalUnitScheduleResponse getUnitSchedule(
        UUID shopId,
        UUID actorUserId,
        Instant from,
        Instant to,
        UUID variantId
    ) {
        Instant now = Instant.now(clock);
        Instant start = from != null ? from : now.truncatedTo(ChronoUnit.DAYS);
        Instant end = to != null ? to : start.plus(14, ChronoUnit.DAYS);
        int bufferHours = resolvePostReturnBufferHours(shopId);
        List<RentalUnitResponse> units = listUnits(shopId, actorUserId, variantId, null);

        List<RentalUnitScheduleResponse.UnitScheduleRow> rows = units.stream()
            .map(u -> {
                List<RentalUnitScheduleResponse.UnitBusyBlock> blocks = new ArrayList<>();
                if (u.physicalCondition() == RentalUnitCondition.OUT && u.activePickupAt() != null && u.activeReturnDueAt() != null) {
                    Instant effectiveReturn = u.activeReturnDueAt().isBefore(now) ? now : u.activeReturnDueAt();
                    blocks.add(new RentalUnitScheduleResponse.UnitBusyBlock(
                        "OUT",
                        u.activePickupAt(),
                        effectiveReturn,
                        u.activeOrderId(),
                        u.activeOrderCode(),
                        u.activeCustomerName()
                    ));
                    if (bufferHours > 0) {
                        blocks.add(new RentalUnitScheduleResponse.UnitBusyBlock(
                            "CLEANING",
                            effectiveReturn,
                            effectiveReturn.plus(bufferHours, ChronoUnit.HOURS),
                            u.activeOrderId(),
                            u.activeOrderCode(),
                            u.activeCustomerName()
                        ));
                    }
                } else if (u.physicalCondition() == RentalUnitCondition.CLEANING
                    && u.actualReadyAt() != null
                    && u.actualReadyAt().isAfter(now)) {
                    blocks.add(new RentalUnitScheduleResponse.UnitBusyBlock(
                        "CLEANING",
                        now.truncatedTo(ChronoUnit.DAYS),
                        u.actualReadyAt(),
                        null,
                        null,
                        null
                    ));
                } else if (u.physicalCondition().countsAsMaintenance()) {
                    blocks.add(new RentalUnitScheduleResponse.UnitBusyBlock(
                        u.physicalCondition().name(),
                        start,
                        end,
                        null,
                        null,
                        null
                    ));
                }
                return new RentalUnitScheduleResponse.UnitScheduleRow(
                    u.id(),
                    u.variantId(),
                    u.productTitle(),
                    u.variantSku(),
                    u.sizeLabel(),
                    u.colorLabel(),
                    u.unitCode(),
                    u.physicalCondition(),
                    u.actualReadyAt(),
                    u.activeOrderId(),
                    u.activeOrderCode(),
                    u.activeCustomerName(),
                    u.activePickupAt(),
                    u.activeReturnDueAt(),
                    blocks
                );
            })
            .toList();

        return new RentalUnitScheduleResponse(start, end, rows);
    }

    @Transactional
    public List<RentalUnitResponse> createUnits(
        UUID shopId,
        UUID actorUserId,
        UUID variantId,
        int count,
        String customPrefix,
        RentalUnitCondition initialCondition
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (count < 1 || count > 50) {
            throw new BusinessRuleException("INVALID_UNIT_COUNT", "Số lượng chiếc thêm mỗi lần phải từ 1 đến 50");
        }
        RentalUnitCondition condition = initialCondition != null ? initialCondition : RentalUnitCondition.READY;
        if (condition == RentalUnitCondition.OUT) {
            throw new BusinessRuleException("CANNOT_CREATE_OUT_UNIT", "Không thể tạo chiếc mới ở trạng thái Đang cho thuê");
        }

        CatalogQueryApi.VariantCatalogInfo variant = catalogQueryApi.findVariant(shopId, variantId)
            .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể trong cửa hàng"));

        rentalStockRepository.ensureRowExists(shopId, variantId);
        rentalStockRepository.findForUpdate(shopId, variantId);

        String prefix = (customPrefix != null && !customPrefix.isBlank())
            ? customPrefix.trim()
            : variant.variantSku();
        if (prefix.length() > 80) {
            prefix = prefix.substring(0, 80);
        }

        List<RentalUnitEntity> existingUnits = unitRepository.findAllByShopIdAndVariantIdAndRetiredFalseOrderByUnitCodeAsc(shopId, variantId);
        int seq = existingUnits.size();
        List<RentalUnitEntity> created = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String candidateCode;
            do {
                seq++;
                candidateCode = prefix + "-" + String.format("%02d", seq);
            } while (unitRepository.existsByShopIdAndUnitCode(shopId, candidateCode));

            String qrToken = "DXU-" + UUID.randomUUID().toString().replace("-", "");
            created.add(new RentalUnitEntity(shopId, variantId, qrToken, candidateCode, condition));
        }
        unitRepository.saveAll(created);

        syncVariantRentalStock(shopId, variantId);

        Instant now = Instant.now(clock);
        movementRepository.save(new InventoryMovementEntity(
            shopId,
            variantId,
            "RENTAL_UNIT_CREATE",
            count,
            "Tạo mới " + count + " chiếc (" + condition.name() + ")",
            actorUserId,
            now
        ));

        return created.stream()
            .map(u -> new RentalUnitResponse(
                u.getId(),
                u.getShopId(),
                u.getVariantId(),
                variant.productTitle(),
                variant.variantSku(),
                variant.sizeLabel(),
                variant.colorLabel(),
                u.getUnitCode(),
                u.getQrToken(),
                u.getPhysicalCondition(),
                u.getActualReadyAt(),
                null,
                null,
                null,
                null,
                null
            ))
            .toList();
    }

    @Transactional
    public RentalUnitResponse updateCondition(
        UUID shopId,
        UUID actorUserId,
        UUID unitId,
        RentalUnitCondition targetCondition,
        Instant actualReadyAt
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        if (targetCondition == RentalUnitCondition.OUT) {
            throw new BusinessRuleException("CANNOT_SET_OUT_MANUALLY", "Chỉ chuyển sang Đang cho thuê khi giao đơn cho khách");
        }

        RentalUnitEntity unit = unitRepository.findActiveForUpdate(shopId, unitId)
            .orElseThrow(() -> new ResourceNotFoundException("RENTAL_UNIT_NOT_FOUND", "Không tìm thấy chiếc đồ thuê"));

        ensureNotCurrentlyRented(shopId, unit);

        boolean wasUsable = !unit.getPhysicalCondition().countsAsMaintenance();
        boolean willBeUsable = !targetCondition.countsAsMaintenance();
        if (wasUsable && !willBeUsable) {
            ensureUsableCapacityAfterReduction(shopId, unit.getVariantId(), 1);
        }

        unit.updateCondition(targetCondition, targetCondition == RentalUnitCondition.READY ? null : actualReadyAt);
        unitRepository.save(unit);
        syncVariantRentalStock(shopId, unit.getVariantId());

        return toSingleResponse(shopId, unit);
    }

    @Transactional
    public RentalUnitResponse markReadyFromCleaning(UUID shopId, UUID actorUserId, UUID unitId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);

        RentalUnitEntity unit = unitRepository.findActiveForUpdate(shopId, unitId)
            .orElseThrow(() -> new ResourceNotFoundException("RENTAL_UNIT_NOT_FOUND", "Không tìm thấy chiếc đồ thuê"));

        ensureNotCurrentlyRented(shopId, unit);
        if (unit.getPhysicalCondition() != RentalUnitCondition.CLEANING) {
            throw new BusinessRuleException("UNIT_NOT_CLEANING", "Chiếc này không ở trạng thái Đang giặt ủi");
        }

        unit.updateCondition(RentalUnitCondition.READY, null);
        unitRepository.save(unit);
        syncVariantRentalStock(shopId, unit.getVariantId());
        releaseLatestCompletedOrderBufferIfAllUnitsReady(shopId, unit.getId(), Instant.now(clock));

        return toSingleResponse(shopId, unit);
    }

    private void releaseLatestCompletedOrderBufferIfAllUnitsReady(UUID shopId, UUID unitId, Instant now) {
        List<UUID> latestOrders = jdbcTemplate.query(
            """
            SELECT order_id
            FROM rental_order_unit_assignments
            WHERE shop_id = ? AND rental_unit_id = ?
            ORDER BY assigned_at DESC
            LIMIT 1
            """,
            (rs, rowNum) -> rs.getObject("order_id", UUID.class),
            shopId,
            unitId
        );
        if (latestOrders.isEmpty()) {
            return;
        }
        UUID orderId = latestOrders.get(0);
        Integer stillCleaningCount = jdbcTemplate.queryForObject(
            """
            SELECT COUNT(*)
            FROM rental_order_unit_assignments a
            JOIN rental_units ru
              ON ru.shop_id = a.shop_id AND ru.id = a.rental_unit_id
            WHERE a.shop_id = ?
              AND a.order_id = ?
              AND ru.is_retired = false
              AND ru.physical_condition = 'CLEANING'
            """,
            Integer.class,
            shopId,
            orderId
        );
        if (stillCleaningCount != null && stillCleaningCount == 0) {
            java.sql.Timestamp nowTs = java.sql.Timestamp.from(now);
            jdbcTemplate.update(
                """
                UPDATE rental_orders
                SET block_end_at = LEAST(block_end_at, ?),
                    buffer_released_at = COALESCE(buffer_released_at, ?)
                WHERE shop_id = ?
                  AND id = ?
                  AND status = 'COMPLETED'
                """,
                nowTs,
                nowTs,
                shopId,
                orderId
            );
        }
    }

    @Transactional
    public void retireUnit(UUID shopId, UUID actorUserId, UUID unitId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        RentalUnitEntity unit = unitRepository.findActiveForUpdate(shopId, unitId)
            .orElseThrow(() -> new ResourceNotFoundException("RENTAL_UNIT_NOT_FOUND", "Không tìm thấy chiếc đồ thuê"));

        ensureNotCurrentlyRented(shopId, unit);

        if (!unit.getPhysicalCondition().countsAsMaintenance()) {
            ensureUsableCapacityAfterReduction(shopId, unit.getVariantId(), 1);
        }

        unit.retire();
        unitRepository.save(unit);
        syncVariantRentalStock(shopId, unit.getVariantId());

        movementRepository.save(new InventoryMovementEntity(
            shopId,
            unit.getVariantId(),
            "RENTAL_UNIT_RETIRE",
            -1,
            "Ngừng sử dụng chiếc " + unit.getUnitCode(),
            actorUserId,
            Instant.now(clock)
        ));
    }

    /**
     * Synchronizes rental_units when legacy quantity-based adjustRentalStock is called.
     */
    @Transactional
    public void syncUnitsForStockAdjustment(UUID shopId, UUID variantId, int totalDelta, int maintenanceDelta) {
        CatalogQueryApi.VariantCatalogInfo variant = catalogQueryApi.findVariant(shopId, variantId)
            .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy biến thể trong cửa hàng"));

        List<RentalUnitEntity> activeUnits = unitRepository.findAllActiveByVariantForUpdate(shopId, variantId);
        int maintRemainingToApply = maintenanceDelta;

        if (totalDelta > 0) {
            String prefix = variant.variantSku().length() > 80
                ? variant.variantSku().substring(0, 80)
                : variant.variantSku();
            int seq = activeUnits.size();
            List<RentalUnitEntity> toCreate = new ArrayList<>();
            for (int i = 0; i < totalDelta; i++) {
                String candidateCode;
                do {
                    seq++;
                    candidateCode = prefix + "-" + String.format("%02d", seq);
                } while (unitRepository.existsByShopIdAndUnitCode(shopId, candidateCode));

                RentalUnitCondition cond = RentalUnitCondition.READY;
                if (maintRemainingToApply > 0) {
                    cond = RentalUnitCondition.MAINTENANCE;
                    maintRemainingToApply--;
                }
                toCreate.add(new RentalUnitEntity(
                    shopId,
                    variantId,
                    "DXU-" + UUID.randomUUID().toString().replace("-", ""),
                    candidateCode,
                    cond
                ));
            }
            unitRepository.saveAll(toCreate);
            activeUnits = new ArrayList<>(activeUnits);
            activeUnits.addAll(toCreate);
        } else if (totalDelta < 0) {
            int toRetireCount = -totalDelta;
            List<RentalUnitEntity> candidates = new ArrayList<>(activeUnits.stream()
                .filter(u -> u.getPhysicalCondition() != RentalUnitCondition.OUT)
                .toList());

            if (candidates.size() < toRetireCount) {
                throw new ConflictException(
                    "RENTAL_STOCK_IN_USE",
                    "Không đủ chiếc nhàn rỗi (không ở trạng thái Đang cho thuê) để giảm tồn kho."
                );
            }

            // Retire maintenance units first if maintenanceDelta < 0, otherwise retire READY/CLEANING first
            final boolean preferMaintFirst = maintRemainingToApply < 0;
            candidates.sort((a, b) -> {
                boolean aMaint = a.getPhysicalCondition().countsAsMaintenance();
                boolean bMaint = b.getPhysicalCondition().countsAsMaintenance();
                if (preferMaintFirst) {
                    return Boolean.compare(bMaint, aMaint);
                }
                return Boolean.compare(aMaint, bMaint);
            });

            for (int i = 0; i < toRetireCount; i++) {
                RentalUnitEntity victim = candidates.get(i);
                if (victim.getPhysicalCondition().countsAsMaintenance() && maintRemainingToApply < 0) {
                    maintRemainingToApply++;
                }
                victim.retire();
                unitRepository.save(victim);
                activeUnits.remove(victim);
            }
        }

        if (maintRemainingToApply > 0) {
            int moved = 0;
            for (RentalUnitEntity u : activeUnits) {
                if (moved >= maintRemainingToApply) break;
                if (!u.getPhysicalCondition().countsAsMaintenance() && u.getPhysicalCondition() != RentalUnitCondition.OUT) {
                    u.updateCondition(RentalUnitCondition.MAINTENANCE, null);
                    unitRepository.save(u);
                    moved++;
                }
            }
        } else if (maintRemainingToApply < 0) {
            int toRestore = -maintRemainingToApply;
            int moved = 0;
            for (RentalUnitEntity u : activeUnits) {
                if (moved >= toRestore) break;
                if (u.getPhysicalCondition().countsAsMaintenance()) {
                    u.updateCondition(RentalUnitCondition.READY, null);
                    unitRepository.save(u);
                    moved++;
                }
            }
        }

        syncVariantRentalStock(shopId, variantId);
    }

    @Transactional
    public void syncVariantRentalStock(UUID shopId, UUID variantId) {
        rentalStockRepository.ensureRowExists(shopId, variantId);
        RentalStockEntity stock = rentalStockRepository.findForUpdate(shopId, variantId)
            .orElseThrow(() -> new IllegalStateException("Rental stock row missing"));

        List<RentalUnitEntity> activeUnits = unitRepository.findAllActiveByVariantForUpdate(shopId, variantId);
        int total = activeUnits.size();
        int maintenance = (int) activeUnits.stream()
            .filter(u -> u.getPhysicalCondition().countsAsMaintenance())
            .count();

        stock.syncCounts(total, maintenance);
        rentalStockRepository.save(stock);
    }

    private void ensureNotCurrentlyRented(UUID shopId, RentalUnitEntity unit) {
        if (unit.getPhysicalCondition() == RentalUnitCondition.OUT
            || assignmentRepository.existsByShopIdAndRentalUnitIdAndReleasedAtIsNull(shopId, unit.getId())) {
            throw new ConflictException(
                "UNIT_CURRENTLY_RENTED",
                "Chiếc " + unit.getUnitCode() + " đang trong đơn cho thuê, không thể đổi trạng thái hoặc ngừng sử dụng."
            );
        }
    }

    private void ensureUsableCapacityAfterReduction(UUID shopId, UUID variantId, int reduceBy) {
        rentalStockRepository.ensureRowExists(shopId, variantId);
        RentalStockEntity stock = rentalStockRepository.findForUpdate(shopId, variantId)
            .orElseThrow(() -> new IllegalStateException("Rental stock row missing"));

        int newUsable = Math.max(0, (stock.getQuantityTotal() - stock.getQuantityMaintenance()) - reduceBy);
        Instant now = Instant.now(clock);
        Instant windowEnd = now.plus(365, ChronoUnit.DAYS);
        int bufferHours = resolvePostReturnBufferHours(shopId);
        int peakBooked = RentalAvailabilityService.computePeakConcurrency(
            overlapPort.findActiveOverlappingBookings(shopId, variantId, now, windowEnd, bufferHours),
            now,
            windowEnd
        );
        if (newUsable < peakBooked) {
            throw new ConflictException(
                "RENTAL_STOCK_IN_USE",
                "Không thể giảm số chiếc khả dụng xuống " + newUsable + " vì đã có " + peakBooked + " chiếc được đặt lịch."
            );
        }
    }

    private RentalUnitResponse toSingleResponse(UUID shopId, RentalUnitEntity u) {
        CatalogQueryApi.VariantCatalogInfo v = catalogQueryApi.findVariant(shopId, u.getVariantId()).orElse(null);
        return new RentalUnitResponse(
            u.getId(),
            u.getShopId(),
            u.getVariantId(),
            v != null ? v.productTitle() : "Sản phẩm",
            v != null ? v.variantSku() : "",
            v != null ? v.sizeLabel() : null,
            v != null ? v.colorLabel() : null,
            u.getUnitCode(),
            u.getQrToken(),
            u.getPhysicalCondition(),
            u.getActualReadyAt(),
            null,
            null,
            null,
            null,
            null
        );
    }

    private Map<UUID, ActiveOrderBrief> loadActiveOrderBriefs(UUID shopId, Set<UUID> orderIds) {
        if (orderIds.isEmpty()) {
            return Map.of();
        }
        UUID[] idArray = orderIds.toArray(UUID[]::new);
        List<ActiveOrderBrief> rows = jdbcTemplate.query(
            """
            SELECT ro.id, ro.public_code, cp.contact_name, ro.pickup_at, ro.return_due_at
            FROM rental_orders ro
            LEFT JOIN customer_profiles cp
              ON cp.shop_id = ro.shop_id AND cp.id = ro.customer_id
            WHERE ro.shop_id = ?
              AND ro.id = ANY(?)
            """,
            (rs, rowNum) -> new ActiveOrderBrief(
                rs.getObject("id", UUID.class),
                rs.getString("public_code"),
                rs.getString("contact_name"),
                rs.getTimestamp("pickup_at") != null ? rs.getTimestamp("pickup_at").toInstant() : null,
                rs.getTimestamp("return_due_at") != null ? rs.getTimestamp("return_due_at").toInstant() : null
            ),
            shopId,
            idArray
        );
        return rows.stream().collect(Collectors.toMap(ActiveOrderBrief::orderId, r -> r, (a, b) -> a));
    }

    private int resolvePostReturnBufferHours(UUID shopId) {
        return shopDirectory.findOperationalInfoByShopId(shopId)
            .map(ShopDirectory.ShopOperationalInfo::postReturnBufferHours)
            .orElse(24);
    }
}
