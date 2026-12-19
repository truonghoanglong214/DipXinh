package com.dipxinh.operations.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.notification.api.EmailOutboxApi;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.operations.internal.domain.FittingAppointmentStatus;
import com.dipxinh.operations.internal.infrastructure.entity.FittingAppointmentEntity;
import com.dipxinh.operations.internal.infrastructure.entity.FittingItemEntity;
import com.dipxinh.operations.internal.infrastructure.entity.FittingPolicyEntity;
import com.dipxinh.operations.internal.infrastructure.repository.SpringDataFittingAppointmentRepository;
import com.dipxinh.operations.internal.infrastructure.repository.SpringDataFittingItemRepository;
import com.dipxinh.operations.internal.infrastructure.repository.SpringDataFittingPolicyRepository;
import com.dipxinh.operations.internal.web.dto.BookFittingAppointmentRequest;
import com.dipxinh.operations.internal.web.dto.FittingAppointmentResponse;
import com.dipxinh.operations.internal.web.dto.FittingPolicyDto;
import com.dipxinh.operations.internal.web.dto.FittingSlotsDayResponse;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class FittingService {

    private static final EnumSet<FittingAppointmentStatus> ACTIVE_STATUSES = EnumSet.of(
        FittingAppointmentStatus.PENDING,
        FittingAppointmentStatus.CONFIRMED
    );
    private static final DateTimeFormatter HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final int MAX_ACTIVE_PER_CUSTOMER = 3;
    private static final int MAX_BOOKINGS_PER_IP_WINDOW = 20;
    private static final Duration RATE_LIMIT_WINDOW = Duration.ofMinutes(10);

    private final Map<String, Deque<Instant>> ipBurstTracker = new ConcurrentHashMap<>();

    private final ShopDirectory shopDirectory;
    private final TenantGuard tenantGuard;
    private final CatalogQueryApi catalogQueryApi;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final ShopNotificationApi shopNotificationApi;
    private final EmailOutboxApi emailOutboxApi;
    private final SpringDataFittingPolicyRepository policyRepo;
    private final SpringDataFittingAppointmentRepository appointmentRepo;
    private final SpringDataFittingItemRepository itemRepo;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public FittingService(
        ShopDirectory shopDirectory,
        TenantGuard tenantGuard,
        CatalogQueryApi catalogQueryApi,
        CustomerDirectoryApi customerDirectoryApi,
        ShopNotificationApi shopNotificationApi,
        EmailOutboxApi emailOutboxApi,
        SpringDataFittingPolicyRepository policyRepo,
        SpringDataFittingAppointmentRepository appointmentRepo,
        SpringDataFittingItemRepository itemRepo,
        JdbcTemplate jdbcTemplate,
        ObjectMapper objectMapper,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.tenantGuard = tenantGuard;
        this.catalogQueryApi = catalogQueryApi;
        this.customerDirectoryApi = customerDirectoryApi;
        this.shopNotificationApi = shopNotificationApi;
        this.emailOutboxApi = emailOutboxApi;
        this.policyRepo = policyRepo;
        this.appointmentRepo = appointmentRepo;
        this.itemRepo = itemRepo;
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public FittingSlotsDayResponse getStorefrontSlots(String slug, LocalDate date) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        return buildSlotsForShop(shop, date);
    }

    @Transactional(readOnly = true)
    public FittingSlotsDayResponse getSlotsByShopId(UUID shopId, LocalDate date) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        return buildSlotsForShop(shop, date);
    }

    private FittingSlotsDayResponse buildSlotsForShop(ShopDirectory.ShopOperationalInfo shop, LocalDate date) {
        FittingPolicyEntity policy = policyRepo.findById(shop.id())
            .orElseGet(() -> new FittingPolicyEntity(shop.id(), 30, 2, 0));

        ZoneId zoneId = resolveZone(shop.timeZone());
        LocalTime[] hours = parseBusinessHours(shop.businessHours());
        LocalTime openTime = hours[0];
        LocalTime closeTime = hours[1];

        ZonedDateTime dayStartZdt = date.atTime(openTime).atZone(zoneId);
        ZonedDateTime dayEndZdt = date.atTime(closeTime).atZone(zoneId);
        if (!dayEndZdt.isAfter(dayStartZdt)) {
            return new FittingSlotsDayResponse(date.toString(), policy.getSlotMinutes(), policy.getCapacity(), zoneId.getId(), List.of());
        }

        List<FittingAppointmentEntity> activeAppointments = appointmentRepo.findOverlappingByStatuses(
            shop.id(),
            ACTIVE_STATUSES,
            dayStartZdt.toInstant(),
            dayEndZdt.toInstant()
        );

        Instant now = Instant.now(clock);
        int slotMinutes = Math.max(15, policy.getSlotMinutes());
        int bufferMinutes = Math.max(0, policy.getBufferMinutes());
        int stepMinutes = slotMinutes + bufferMinutes;
        int capacity = Math.max(1, policy.getCapacity());

        List<FittingSlotsDayResponse.FittingSlotItem> slots = new ArrayList<>();
        ZonedDateTime cursor = dayStartZdt;
        while (!cursor.plusMinutes(slotMinutes).isAfter(dayEndZdt)) {
            ZonedDateTime slotEnd = cursor.plusMinutes(slotMinutes);
            Instant sStart = cursor.toInstant();
            Instant sEnd = slotEnd.toInstant();

            int bookedCount = (int) activeAppointments.stream()
                .filter(a -> a.getStartsAt().isBefore(sEnd) && a.getEndsAt().isAfter(sStart))
                .count();
            int remainingSeats = Math.max(0, capacity - bookedCount);
            boolean isPast = !sStart.isAfter(now);
            boolean isAvailable = !isPast && remainingSeats > 0;

            String label = cursor.toLocalTime().format(HH_MM) + " – " + slotEnd.toLocalTime().format(HH_MM);
            slots.add(new FittingSlotsDayResponse.FittingSlotItem(
                sStart,
                sEnd,
                label,
                capacity,
                bookedCount,
                remainingSeats,
                isPast,
                isAvailable
            ));

            cursor = cursor.plusMinutes(stepMinutes);
        }

        return new FittingSlotsDayResponse(date.toString(), slotMinutes, capacity, zoneId.getId(), slots);
    }

    @Transactional
    public FittingAppointmentResponse bookStorefrontFitting(
        String slug,
        BookFittingAppointmentRequest request,
        String clientIp
    ) {
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findActiveStorefrontOperationalBySlug(slug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Instant now = Instant.now(clock);
        enforceIpRateLimit(clientIp, now);

        UUID shopId = shop.id();
        policyRepo.ensureDefaultExists(shopId);
        FittingPolicyEntity policy = policyRepo.findForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cấu hình phòng thử"));

        int slotMinutes = Math.max(15, policy.getSlotMinutes());
        int bufferMinutes = Math.max(0, policy.getBufferMinutes());
        int stepMinutes = slotMinutes + bufferMinutes;
        int capacity = Math.max(1, policy.getCapacity());

        Instant startsAt = request.startsAt();
        Instant endsAt = startsAt.plusSeconds(slotMinutes * 60L);
        if (!startsAt.isAfter(now)) {
            throw new BusinessRuleException("INVALID_FITTING_SLOT", "Khung giờ thử đồ đã qua, vui lòng chọn giờ khác");
        }

        ZoneId zoneId = resolveZone(shop.timeZone());
        LocalTime[] hours = parseBusinessHours(shop.businessHours());
        ZonedDateTime localStart = startsAt.atZone(zoneId);
        ZonedDateTime localEnd = endsAt.atZone(zoneId);
        if (!localStart.toLocalDate().equals(localEnd.toLocalDate())
            || localStart.toLocalTime().isBefore(hours[0])
            || localEnd.toLocalTime().isAfter(hours[1])) {
            throw new BusinessRuleException("OUTSIDE_BUSINESS_HOURS", "Khung giờ chọn nằm ngoài giờ mở cửa của cửa hàng");
        }
        long minutesSinceOpen = java.time.Duration.between(hours[0], localStart.toLocalTime()).toMinutes();
        if (localStart.getSecond() != 0 || localStart.getNano() != 0 || minutesSinceOpen < 0 || minutesSinceOpen % stepMinutes != 0) {
            throw new BusinessRuleException("INVALID_FITTING_SLOT", "Khung giờ thử đồ không khớp với lưới khung giờ của cửa hàng");
        }

        List<FittingAppointmentEntity> overlapping = appointmentRepo.findOverlappingByStatuses(
            shopId,
            ACTIVE_STATUSES,
            startsAt,
            endsAt
        );
        if (overlapping.size() >= capacity) {
            throw new ConflictException("FITTING_SLOT_FULL", "Khung giờ này vừa kín chỗ, vui lòng chọn khung giờ khác");
        }

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findOrCreateAnonymousFittingCustomer(
            shopId,
            request.customerName(),
            request.customerPhone(),
            request.customerEmail()
        );

        long activeForCustomer = appointmentRepo.countByShopIdAndCustomerIdAndStatusInAndEndsAtAfter(
            shopId,
            customer.id(),
            ACTIVE_STATUSES,
            now
        );
        if (activeForCustomer >= MAX_ACTIVE_PER_CUSTOMER) {
            throw new TooManyRequestsException(
                "TOO_MANY_FITTING_REQUESTS",
                "Số điện thoại này đang có nhiều lịch hẹn thử đồ chưa hoàn tất. Vui lòng liên hệ cửa hàng để điều chỉnh."
            );
        }

        List<UUID> uniqueVariantIds = request.variantIds() != null
            ? request.variantIds().stream().filter(Objects::nonNull).distinct().toList()
            : List.of();
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantMap = new LinkedHashMap<>();
        for (UUID vid : uniqueVariantIds) {
            CatalogQueryApi.VariantCatalogInfo vInfo = catalogQueryApi.findVariant(shopId, vid)
                .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy mẫu trang phục được chọn"));
            if (!vInfo.isPublished()) {
                throw new ResourceNotFoundException("PRODUCT_NOT_PUBLISHED", "Mẫu trang phục hiện không còn hiển thị");
            }
            variantMap.put(vid, vInfo);
        }

        FittingAppointmentEntity saved = appointmentRepo.save(new FittingAppointmentEntity(
            shopId,
            customer.id(),
            startsAt,
            endsAt,
            FittingAppointmentStatus.CONFIRMED,
            request.notes() != null && !request.notes().isBlank() ? request.notes().trim() : null
        ));

        for (UUID vid : uniqueVariantIds) {
            itemRepo.save(new FittingItemEntity(shopId, saved.getId(), vid));
        }

        shopNotificationApi.notifyShopStaff(
            shopId,
            "FITTING_APPOINTMENT_CREATED",
            saved.getId(),
            Map.of(
                "title", "Lịch hẹn thử đồ mới",
                "message", customer.contactName() + " (" + customer.contactPhone() + ") đặt thử đồ lúc "
                    + localStart.toLocalTime().format(HH_MM) + " ngày " + localStart.toLocalDate() + ".",
                "appointmentId", saved.getId().toString(),
                "targetPath", "/dashboard/" + shop.slug() + "/schedule?tab=fittings"
            )
        );

        if (request.customerEmail() != null && !request.customerEmail().isBlank()) {
            String timeText = localStart.toLocalTime().format(HH_MM) + " ngày " + localStart.toLocalDate();
            String subject = "[" + shop.name() + "] Xác nhận lịch hẹn thử đồ lúc " + timeText;
            String text = "Xin chào " + request.customerName().trim() + ", lịch hẹn thử đồ của bạn tại " + shop.name()
                + " vào lúc " + timeText + " đã được xác nhận.";
            String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(request.customerName().trim()) + "</strong>,</p><p>Lịch hẹn thử đồ của bạn tại <strong>"
                + HtmlEscapeUtils.escapeHtml(shop.name()) + "</strong> vào lúc <strong>" + HtmlEscapeUtils.escapeHtml(timeText) + "</strong> đã được xác nhận.</p>";
            emailOutboxApi.enqueueEmail(shopId, "FITTING_APPOINTMENT_CONFIRMED", saved.getId(), request.customerEmail().trim(), subject, html, text);
        }

        CustomerDirectoryApi.CustomerInfo publicCustomer = new CustomerDirectoryApi.CustomerInfo(
            customer.id(),
            customer.shopId(),
            null,
            request.customerName().trim(),
            request.customerPhone().trim(),
            null
        );
        return buildAppointmentResponse(saved, shop.name(), publicCustomer, uniqueVariantIds, variantMap);
    }

    @Transactional
    public FittingAppointmentResponse createShopAppointment(
        UUID shopId,
        UUID actorUserId,
        BookFittingAppointmentRequest request
    ) {
        tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        Instant now = Instant.now(clock);
        if (request.startsAt().isBefore(now.minusSeconds(60))) {
            throw new BusinessRuleException("INVALID_FITTING_SLOT", "Không thể đặt lịch hẹn thử đồ trong quá khứ");
        }

        Instant[] slotWindow = validateAndLockSlot(shop, request.startsAt(), null);
        Instant startsAt = slotWindow[0];
        Instant endsAt = slotWindow[1];

        List<UUID> uniqueVariantIds = request.variantIds() == null ? List.of() : request.variantIds().stream().distinct().toList();
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantMap = new HashMap<>();
        for (UUID vid : uniqueVariantIds) {
            CatalogQueryApi.VariantCatalogInfo v = catalogQueryApi.findVariant(shopId, vid)
                .orElseThrow(() -> new ResourceNotFoundException("VARIANT_NOT_FOUND", "Không tìm thấy mẫu trang phục muốn thử"));
            variantMap.put(vid, v);
        }

        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findOrCreateAnonymousFittingCustomer(
            shopId,
            request.customerName(),
            request.customerPhone(),
            request.customerEmail()
        );

        FittingAppointmentEntity saved = appointmentRepo.save(new FittingAppointmentEntity(
            shopId,
            customer.id(),
            startsAt,
            endsAt,
            FittingAppointmentStatus.CONFIRMED,
            request.notes() != null ? request.notes().trim() : null
        ));
        for (UUID vid : uniqueVariantIds) {
            itemRepo.save(new FittingItemEntity(shopId, saved.getId(), vid));
        }

        return buildAppointmentResponse(saved, shop.name(), customer, uniqueVariantIds, variantMap);
    }

    @Transactional
    public FittingAppointmentResponse rescheduleAppointment(
        UUID shopId,
        UUID appointmentId,
        UUID actorUserId,
        Instant newStartsAt
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        FittingAppointmentEntity entity = appointmentRepo.findByShopIdAndId(shopId, appointmentId)
            .orElseThrow(() -> new ResourceNotFoundException("FITTING_NOT_FOUND", "Không tìm thấy lịch hẹn thử đồ"));
        if (entity.getStatus() != FittingAppointmentStatus.CONFIRMED) {
            throw new BusinessRuleException("INVALID_FITTING_STATUS", "Chỉ có thể đổi giờ cho lịch hẹn đang ở trạng thái CONFIRMED");
        }

        Instant now = Instant.now(clock);
        if (newStartsAt.isBefore(now.minusSeconds(60))) {
            throw new BusinessRuleException("INVALID_FITTING_SLOT", "Không thể đổi lịch hẹn về quá khứ");
        }

        Instant[] slotWindow = validateAndLockSlot(shop, newStartsAt, appointmentId);
        entity.reschedule(slotWindow[0], slotWindow[1]);
        FittingAppointmentEntity saved = appointmentRepo.save(entity);
        return toSingleResponse(saved, shop);
    }

    private Instant[] validateAndLockSlot(
        ShopDirectory.ShopOperationalInfo shop,
        Instant rawStartsAt,
        UUID excludeAppointmentId
    ) {
        UUID shopId = shop.id();
        policyRepo.ensureDefaultExists(shopId);
        FittingPolicyEntity policy = policyRepo.findForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cấu hình phòng thử"));

        int slotMinutes = policy.getSlotMinutes();
        int capacity = policy.getCapacity();
        int stepMinutes = slotMinutes + policy.getBufferMinutes();
        Instant startsAt = rawStartsAt.truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
        Instant endsAt = startsAt.plusSeconds(slotMinutes * 60L);

        ZoneId zoneId = resolveZone(shop.timeZone());
        LocalTime[] hours = parseBusinessHours(shop.businessHours());
        ZonedDateTime localStart = startsAt.atZone(zoneId);
        ZonedDateTime localEnd = endsAt.atZone(zoneId);
        if (!localStart.toLocalDate().equals(localEnd.toLocalDate())
            || localStart.toLocalTime().isBefore(hours[0])
            || localEnd.toLocalTime().isAfter(hours[1])) {
            throw new BusinessRuleException("OUTSIDE_BUSINESS_HOURS", "Khung giờ chọn nằm ngoài giờ mở cửa của cửa hàng");
        }
        long minutesSinceOpen = java.time.Duration.between(hours[0], localStart.toLocalTime()).toMinutes();
        if (localStart.getSecond() != 0 || localStart.getNano() != 0 || minutesSinceOpen < 0 || minutesSinceOpen % stepMinutes != 0) {
            throw new BusinessRuleException("INVALID_FITTING_SLOT", "Khung giờ thử đồ không khớp với lưới khung giờ của cửa hàng");
        }

        List<FittingAppointmentEntity> overlapping = appointmentRepo.findOverlappingByStatuses(
            shopId,
            ACTIVE_STATUSES,
            startsAt,
            endsAt
        );
        long count = excludeAppointmentId == null
            ? overlapping.size()
            : overlapping.stream().filter(a -> !excludeAppointmentId.equals(a.getId())).count();
        if (count >= capacity) {
            throw new ConflictException("FITTING_SLOT_FULL", "Khung giờ thử đồ này đã đủ số lượng khách, vui lòng chọn giờ khác.");
        }
        return new Instant[]{ startsAt, endsAt };
    }

    @Transactional(readOnly = true)
    public List<FittingAppointmentResponse> listShopAppointments(UUID shopId, UUID actorUserId, LocalDate date) {
        return listShopAppointments(shopId, actorUserId, date, null);
    }

    @Transactional(readOnly = true)
    public List<FittingAppointmentResponse> listShopAppointments(UUID shopId, UUID actorUserId, LocalDate date, UUID customerId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        List<FittingAppointmentEntity> appointments;
        if (date != null) {
            ZoneId zoneId = resolveZone(shop.timeZone());
            Instant start = date.atStartOfDay(zoneId).toInstant();
            Instant end = date.plusDays(1).atStartOfDay(zoneId).toInstant();
            appointments = appointmentRepo.findAllByShopIdAndDayRange(shopId, start, end);
        } else {
            appointments = appointmentRepo.findAllByShopIdOrderByStartsAtAsc(shopId);
        }
        if (customerId != null) {
            appointments = appointments.stream().filter(a -> customerId.equals(a.getCustomerId())).toList();
        }

        if (appointments.isEmpty()) {
            return List.of();
        }

        Map<UUID, CustomerDirectoryApi.CustomerInfo> customersById = customerDirectoryApi.findAllByIds(
            appointments.stream().map(FittingAppointmentEntity::getCustomerId).collect(Collectors.toSet())
        );
        Map<UUID, List<UUID>> variantIdsByApp = itemRepo.findAllByIdShopIdAndIdAppointmentIdIn(
            shopId,
            appointments.stream().map(FittingAppointmentEntity::getId).toList()
        ).stream().collect(Collectors.groupingBy(
            fi -> fi.getId().getAppointmentId(),
            Collectors.mapping(fi -> fi.getId().getVariantId(), Collectors.toList())
        ));

        Map<UUID, CatalogQueryApi.VariantCatalogInfo> catalogMap = catalogQueryApi.findAllVariantsByShop(shopId).stream()
            .collect(Collectors.toMap(CatalogQueryApi.VariantCatalogInfo::variantId, v -> v));

        return appointments.stream()
            .map(a -> buildAppointmentResponse(
                a,
                shop.name(),
                customersById.get(a.getCustomerId()),
                variantIdsByApp.getOrDefault(a.getId(), List.of()),
                catalogMap
            ))
            .toList();
    }

    @Transactional
    public FittingAppointmentResponse updateAppointmentStatus(
        UUID shopId,
        UUID appointmentId,
        UUID actorUserId,
        String statusRaw
    ) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        ShopDirectory.ShopOperationalInfo shop = shopDirectory.findOperationalInfoByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));

        FittingAppointmentEntity entity = appointmentRepo.findByShopIdAndId(shopId, appointmentId)
            .orElseThrow(() -> new ResourceNotFoundException("FITTING_NOT_FOUND", "Không tìm thấy lịch hẹn thử đồ"));

        FittingAppointmentStatus nextStatus = parseStatus(statusRaw);
        if (entity.getStatus() == nextStatus) {
            return toSingleResponse(entity, shop);
        }
        if (entity.getStatus() == FittingAppointmentStatus.COMPLETED
            || entity.getStatus() == FittingAppointmentStatus.CANCELLED
            || entity.getStatus() == FittingAppointmentStatus.NO_SHOW) {
            throw new BusinessRuleException("INVALID_FITTING_STATUS", "Lịch hẹn đã kết thúc hoặc đã hủy, không thể chuyển trạng thái");
        }

        entity.updateStatus(nextStatus);
        FittingAppointmentEntity saved = appointmentRepo.save(entity);
        FittingAppointmentResponse response = toSingleResponse(saved, shop);
        if (nextStatus == FittingAppointmentStatus.CANCELLED
            && response.customer() != null
            && response.customer().contactEmail() != null
            && !response.customer().contactEmail().isBlank()) {
            String subject = "[" + shop.name() + "] Lịch hẹn thử đồ đã bị hủy";
            String text = "Lịch hẹn thử đồ vào lúc " + saved.getStartsAt() + " tại " + shop.name() + " đã được hủy.";
            String html = "<p>Xin chào <strong>" + HtmlEscapeUtils.escapeHtml(response.customer().contactName()) + "</strong>,</p><p>" + HtmlEscapeUtils.escapeHtml(text) + "</p>";
            emailOutboxApi.enqueueEmail(shopId, "FITTING_APPOINTMENT_CANCELLED", saved.getId(), response.customer().contactEmail().trim(), subject, html, text);
        }
        return response;
    }

    @Transactional(readOnly = true)
    public FittingPolicyDto getFittingPolicy(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.STAFF);
        FittingPolicyEntity policy = policyRepo.findById(shopId)
            .orElseGet(() -> new FittingPolicyEntity(shopId, 30, 2, 0));
        return new FittingPolicyDto(policy.getSlotMinutes(), policy.getCapacity(), policy.getBufferMinutes());
    }

    @Transactional
    public FittingPolicyDto updateFittingPolicy(UUID shopId, UUID actorUserId, FittingPolicyDto request) {
        tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);
        policyRepo.ensureDefaultExists(shopId);
        FittingPolicyEntity policy = policyRepo.findForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cấu hình phòng thử"));
        policy.update(request.slotMinutes(), request.capacity(), request.bufferMinutes());
        FittingPolicyEntity saved = policyRepo.save(policy);
        return new FittingPolicyDto(saved.getSlotMinutes(), saved.getCapacity(), saved.getBufferMinutes());
    }

    private FittingAppointmentResponse toSingleResponse(
        FittingAppointmentEntity entity,
        ShopDirectory.ShopOperationalInfo shop
    ) {
        CustomerDirectoryApi.CustomerInfo customer = customerDirectoryApi.findById(entity.getCustomerId()).orElse(null);
        List<UUID> variantIds = itemRepo.findAllByIdShopIdAndIdAppointmentId(shop.id(), entity.getId()).stream()
            .map(fi -> fi.getId().getVariantId())
            .toList();
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantMap = new HashMap<>();
        for (UUID vid : variantIds) {
            catalogQueryApi.findVariant(shop.id(), vid).ifPresent(v -> variantMap.put(vid, v));
        }
        return buildAppointmentResponse(entity, shop.name(), customer, variantIds, variantMap);
    }

    private FittingAppointmentResponse buildAppointmentResponse(
        FittingAppointmentEntity entity,
        String shopName,
        CustomerDirectoryApi.CustomerInfo customer,
        List<UUID> variantIds,
        Map<UUID, CatalogQueryApi.VariantCatalogInfo> variantMap
    ) {
        FittingAppointmentResponse.CustomerSummary customerDto = customer != null
            ? new FittingAppointmentResponse.CustomerSummary(
                customer.id(),
                customer.contactName(),
                customer.contactPhone(),
                customer.contactEmail()
            )
            : null;

        List<FittingAppointmentResponse.FittingItemSummary> itemDtos = variantIds.stream()
            .map(variantMap::get)
            .filter(Objects::nonNull)
            .map(v -> new FittingAppointmentResponse.FittingItemSummary(
                v.variantId(),
                v.productId(),
                v.productTitle(),
                v.variantSku(),
                v.sizeLabel(),
                v.colorLabel(),
                hasVariantAvailabilityConflict(entity.getShopId(), v, entity.getStartsAt(), entity.getEndsAt())
            ))
            .toList();

        return new FittingAppointmentResponse(
            entity.getId(),
            entity.getShopId(),
            shopName,
            entity.getStartsAt(),
            entity.getEndsAt(),
            entity.getStatus().name(),
            entity.getNotes(),
            customerDto,
            itemDtos
        );
    }

    private boolean hasVariantAvailabilityConflict(
        UUID shopId,
        CatalogQueryApi.VariantCatalogInfo variant,
        Instant startsAt,
        Instant endsAt
    ) {
        if (variant.supportsRental()) {
            Integer totalUsable = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity_total - quantity_maintenance), 0) FROM rental_stock WHERE shop_id = ? AND variant_id = ?",
                Integer.class,
                shopId,
                variant.variantId()
            );
            Integer overlappingQty = jdbcTemplate.queryForObject(
                """
                SELECT COALESCE(SUM(roi.quantity), 0)
                FROM rental_order_items roi
                JOIN rental_orders ro ON ro.shop_id = roi.shop_id AND ro.id = roi.order_id
                WHERE roi.shop_id = ?
                  AND roi.variant_id = ?
                  AND ro.status IN ('PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS')
                  AND ro.pickup_at < ?
                  AND COALESCE(ro.block_end_at, ro.return_due_at) > ?
                """,
                Integer.class,
                shopId,
                variant.variantId(),
                java.sql.Timestamp.from(endsAt),
                java.sql.Timestamp.from(startsAt)
            );
            int availRental = (totalUsable != null ? totalUsable : 0) - (overlappingQty != null ? overlappingQty : 0);
            if (availRental > 0) {
                return false;
            }
            if (!variant.supportsSale()) {
                return true;
            }
        }
        if (variant.supportsSale()) {
            Integer availSale = jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(quantity_on_hand - quantity_reserved), 0) FROM sale_stock WHERE shop_id = ? AND variant_id = ?",
                Integer.class,
                shopId,
                variant.variantId()
            );
            return availSale == null || availSale <= 0;
        }
        return false;
    }

    private void enforceIpRateLimit(String clientIp, Instant now) {
        if (clientIp == null || clientIp.isBlank()) {
            return;
        }
        Instant cutoff = now.minus(RATE_LIMIT_WINDOW);
        if (ipBurstTracker.size() > 1000) {
            ipBurstTracker.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    while (!entry.getValue().isEmpty() && entry.getValue().peekFirst().isBefore(cutoff)) {
                        entry.getValue().pollFirst();
                    }
                    return entry.getValue().isEmpty();
                }
            });
        }
        Deque<Instant> timestamps = ipBurstTracker.computeIfAbsent(clientIp, k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= MAX_BOOKINGS_PER_IP_WINDOW) {
                throw new TooManyRequestsException(
                    "TOO_MANY_FITTING_REQUESTS",
                    "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút."
                );
            }
            timestamps.addLast(now);
        }
    }

    private ZoneId resolveZone(String tz) {
        try {
            return tz != null && !tz.isBlank() ? ZoneId.of(tz) : ZoneId.of("Asia/Ho_Chi_Minh");
        } catch (Exception ignored) {
            return ZoneId.of("Asia/Ho_Chi_Minh");
        }
    }

    private LocalTime[] parseBusinessHours(String rawJson) {
        LocalTime defaultOpen = LocalTime.of(9, 0);
        LocalTime defaultClose = LocalTime.of(21, 0);
        if (rawJson == null || rawJson.isBlank()) {
            return new LocalTime[] { defaultOpen, defaultClose };
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            LocalTime open = LocalTime.parse(root.path("open").asString("09:00"));
            LocalTime close = LocalTime.parse(root.path("close").asString("21:00"));
            return new LocalTime[] { open, close };
        } catch (Exception ignored) {
            return new LocalTime[] { defaultOpen, defaultClose };
        }
    }

    private static FittingAppointmentStatus parseStatus(String raw) {
        try {
            return FittingAppointmentStatus.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_FITTING_STATUS", "Trạng thái lịch hẹn không hợp lệ: " + raw);
        }
    }
}
