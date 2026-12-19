package com.dipxinh.identity.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.identity.internal.application.port.out.AppUserRepository;
import com.dipxinh.identity.internal.application.port.out.ShopInvitationRepository;
import com.dipxinh.identity.internal.application.port.out.ShopMembershipRepository;
import com.dipxinh.identity.internal.application.port.out.ShopProvisioningPort;
import com.dipxinh.identity.internal.application.port.out.ShopRepository;
import com.dipxinh.identity.internal.application.port.out.ShopRoleRepository;
import com.dipxinh.identity.internal.domain.AppUser;
import com.dipxinh.identity.internal.domain.Shop;
import com.dipxinh.identity.internal.domain.ShopInvitation;
import com.dipxinh.identity.internal.domain.ShopMembership;
import com.dipxinh.identity.internal.domain.ShopRole;
import com.dipxinh.identity.internal.domain.ShopStatus;
import com.dipxinh.identity.internal.security.TokenHashUtils;
import com.dipxinh.shared.event.EmailOutboxRequestEvent;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ConflictException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.HtmlEscapeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ShopStaffService {

    private static final Logger log = LoggerFactory.getLogger(ShopStaffService.class);
    private static final long INVITATION_TTL_HOURS = 72L;

    public record ShopMemberItem(
        UUID id,
        UUID shopId,
        UUID userId,
        String email,
        String displayName,
        String roleCode,
        String roleDisplayName,
        String status,
        Instant joinedAt
    ) {}

    public record CreatedInvitationResult(
        ShopInvitation invitation,
        String rawToken
    ) {}

    public record AcceptedInvitationResult(
        Shop shop,
        String roleCode
    ) {}

    private final TenantGuard tenantGuard;
    private final ShopRepository shopRepository;
    private final ShopMembershipRepository membershipRepository;
    private final ShopRoleRepository shopRoleRepository;
    private final ShopInvitationRepository invitationRepository;
    private final AppUserRepository appUserRepository;
    private final ShopProvisioningPort shopProvisioningPort;
    private final ApplicationEventPublisher eventPublisher;
    private final String publicUrl;
    private final Clock clock;

    public ShopStaffService(
        TenantGuard tenantGuard,
        ShopRepository shopRepository,
        ShopMembershipRepository membershipRepository,
        ShopRoleRepository shopRoleRepository,
        ShopInvitationRepository invitationRepository,
        AppUserRepository appUserRepository,
        ShopProvisioningPort shopProvisioningPort,
        ApplicationEventPublisher eventPublisher,
        @Value("${app.public-url:http://localhost:5173}") String publicUrl,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.shopRepository = shopRepository;
        this.membershipRepository = membershipRepository;
        this.shopRoleRepository = shopRoleRepository;
        this.invitationRepository = invitationRepository;
        this.appUserRepository = appUserRepository;
        this.shopProvisioningPort = shopProvisioningPort;
        this.eventPublisher = eventPublisher;
        this.publicUrl = publicUrl != null ? publicUrl.replaceAll("/+$", "") : "http://localhost:5173";
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ShopMemberItem> listMembers(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);

        List<ShopMembership> memberships = membershipRepository.findAllByShopId(shopId);
        Map<UUID, ShopRole> rolesById = shopRoleRepository.findAllByShopId(shopId).stream()
            .collect(Collectors.toMap(ShopRole::id, r -> r));

        return memberships.stream()
            .map(m -> {
                AppUser user = appUserRepository.findById(m.userId()).orElse(null);
                ShopRole role = rolesById.get(m.roleId());
                return new ShopMemberItem(
                    m.id(),
                    m.shopId(),
                    m.userId(),
                    user != null ? user.getEmail() : "",
                    user != null ? user.getDisplayName() : "",
                    role != null ? role.code() : ShopRoleCode.STAFF.name(),
                    role != null ? role.displayName() : ShopRoleCode.STAFF.getDisplayName(),
                    m.status(),
                    m.joinedAt()
                );
            })
            .toList();
    }

    @Transactional
    public ShopMemberItem updateMember(
        UUID shopId,
        UUID memberId,
        UUID actorUserId,
        String newStatus,
        String newRoleCode
    ) {
        ShopRoleCode actorRole = tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        ShopMembership target = membershipRepository.findById(memberId)
            .filter(m -> m.shopId().equals(shopId))
            .orElseThrow(() -> new ResourceNotFoundException("MEMBER_NOT_FOUND", "Không tìm thấy nhân viên trong cửa hàng"));

        if (target.userId().equals(actorUserId)) {
            throw new BusinessRuleException("CANNOT_MODIFY_SELF", "Bạn không thể tự thay đổi trạng thái hoặc vai trò của chính mình");
        }

        ShopRole currentRole = shopRoleRepository.findById(target.roleId())
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_ROLE_NOT_FOUND", "Không tìm thấy vai trò hiện tại"));

        ShopRoleCode targetCurrentRole = ShopRoleCode.valueOf(currentRole.code());
        if (targetCurrentRole == ShopRoleCode.OWNER) {
            throw new ForbiddenException("CANNOT_MODIFY_OWNER", "Không thể chỉnh sửa tài khoản Chủ cửa hàng");
        }
        if (targetCurrentRole == ShopRoleCode.MANAGER && actorRole != ShopRoleCode.OWNER) {
            throw new ForbiddenException("OWNER_REQUIRED", "Chỉ Chủ cửa hàng mới được chỉnh sửa Quản lý");
        }

        UUID resolvedRoleId = target.roleId();
        ShopRole resolvedRole = currentRole;
        if (newRoleCode != null && !newRoleCode.isBlank()) {
            ShopRoleCode parsedRole = parseAssignableRole(newRoleCode);
            if (parsedRole == ShopRoleCode.MANAGER && actorRole != ShopRoleCode.OWNER) {
                throw new ForbiddenException("OWNER_REQUIRED", "Chỉ Chủ cửa hàng mới được gán vai trò Quản lý");
            }
            resolvedRole = shopRoleRepository.findByShopIdAndCode(shopId, parsedRole.name())
                .orElseThrow(() -> new ResourceNotFoundException("SHOP_ROLE_NOT_FOUND", "Không tìm thấy vai trò " + parsedRole.name()));
            resolvedRoleId = resolvedRole.id();
        }

        String resolvedStatus = target.status();
        if (newStatus != null && !newStatus.isBlank()) {
            String normalizedStatus = newStatus.trim().toUpperCase(Locale.ROOT);
            if (!"ACTIVE".equals(normalizedStatus) && !"DISABLED".equals(normalizedStatus)) {
                throw new BusinessRuleException("INVALID_MEMBER_STATUS", "Trạng thái nhân viên chỉ chấp nhận ACTIVE hoặc DISABLED");
            }
            if ("ACTIVE".equals(normalizedStatus) && !"ACTIVE".equals(target.status())) {
                enforceStaffLimitForNewActiveMember(shopId);
            }
            resolvedStatus = normalizedStatus;
        }

        ShopMembership updated = membershipRepository.save(new ShopMembership(
            target.id(),
            target.shopId(),
            target.userId(),
            resolvedRoleId,
            resolvedStatus,
            target.joinedAt()
        ));

        AppUser user = appUserRepository.findById(updated.userId()).orElse(null);
        return new ShopMemberItem(
            updated.id(),
            updated.shopId(),
            updated.userId(),
            user != null ? user.getEmail() : "",
            user != null ? user.getDisplayName() : "",
            resolvedRole.code(),
            resolvedRole.displayName(),
            updated.status(),
            updated.joinedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<ShopInvitation> listInvitations(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.MANAGER);
        return invitationRepository.findAllByShopIdOrderByCreatedAtDesc(shopId);
    }

    @Transactional
    public CreatedInvitationResult createInvitation(
        UUID shopId,
        UUID actorUserId,
        String email,
        String roleCode
    ) {
        ShopRoleCode actorRole = tenantGuard.requireActiveSubscriptionForCreate(shopId, actorUserId, ShopRoleCode.MANAGER);

        ShopRoleCode targetRole = parseAssignableRole(roleCode);
        if (targetRole == ShopRoleCode.MANAGER && actorRole != ShopRoleCode.OWNER) {
            throw new ForbiddenException("OWNER_REQUIRED", "Chỉ Chủ cửa hàng mới được mời vai trò Quản lý");
        }

        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        Instant now = Instant.now(clock);

        // Check if already an active member
        appUserRepository.findByEmail(normalizedEmail).ifPresent(existingUser -> {
            membershipRepository.findByShopIdAndUserId(shopId, existingUser.getId())
                .filter(m -> "ACTIVE".equals(m.status()))
                .ifPresent(m -> {
                    throw new ConflictException("ALREADY_SHOP_MEMBER", "Email này đã là nhân viên đang hoạt động của cửa hàng");
                });
        });

        // Check duplicate pending invitation
        if (invitationRepository.existsPendingByShopIdAndEmail(shopId, normalizedEmail, now)) {
            throw new ConflictException("INVITATION_ALREADY_PENDING", "Đã có lời mời đang chờ xử lý cho email này");
        }

        enforceStaffLimitForInvitation(shopId, now);

        String rawToken = TokenHashUtils.generateRandomOpaqueToken();
        String tokenHash = TokenHashUtils.hashSha256(rawToken);
        Instant expiresAt = now.plus(INVITATION_TTL_HOURS, ChronoUnit.HOURS);

        ShopInvitation saved = invitationRepository.save(new ShopInvitation(
            null,
            shopId,
            normalizedEmail,
            targetRole.name(),
            tokenHash,
            "PENDING",
            actorUserId,
            expiresAt,
            null,
            now
        ));

        log.info(
            "Created shop invitation shopId={} email={} role={}",
            shopId, normalizedEmail, targetRole.name()
        );

        String shopName = shopRepository.findById(shopId).map(Shop::name).orElse("DịpXinh");
        String acceptLink = publicUrl + "/invitations/accept?token=" + rawToken;
        String subject = "[DịpXinh] Lời mời tham gia cửa hàng " + shopName;
        String text = "Bạn được mời tham gia quản lý cửa hàng " + shopName
            + " với vai trò " + targetRole.getDisplayName() + ".\n"
            + "Mở liên kết sau để chấp nhận lời mời (hiệu lực 72 giờ):\n" + acceptLink;
        String html = "<p>Bạn được mời tham gia cửa hàng <strong>" + HtmlEscapeUtils.escapeHtml(shopName) + "</strong> với vai trò <strong>" + HtmlEscapeUtils.escapeHtml(targetRole.getDisplayName()) + "</strong>.</p>"
            + "<p><a href=\"" + acceptLink + "\" style=\"display:inline-block;padding:10px 18px;background:#111827;color:#ffffff;text-decoration:none;border-radius:6px;\">Chấp nhận lời mời</a></p>";
        eventPublisher.publishEvent(new EmailOutboxRequestEvent(
            shopId, "SHOP_STAFF_INVITATION", saved.id(), normalizedEmail, subject, html, text
        ));

        return new CreatedInvitationResult(saved, rawToken);
    }

    @Transactional
    public void revokeInvitation(UUID shopId, UUID invitationId, UUID actorUserId) {
        ShopRoleCode actorRole = tenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER);

        ShopInvitation invitation = invitationRepository.findById(invitationId)
            .filter(i -> i.shopId().equals(shopId))
            .orElseThrow(() -> new ResourceNotFoundException("INVITATION_NOT_FOUND", "Không tìm thấy lời mời"));

        if (ShopRoleCode.MANAGER.name().equals(invitation.roleCode()) && actorRole != ShopRoleCode.OWNER) {
            throw new ForbiddenException("OWNER_REQUIRED", "Chỉ Chủ cửa hàng mới được thu hồi lời mời Quản lý");
        }

        if (!invitation.isPending()) {
            throw new BusinessRuleException("INVITATION_NOT_PENDING", "Chỉ có thể thu hồi lời mời đang chờ xác nhận");
        }

        invitationRepository.save(new ShopInvitation(
            invitation.id(),
            invitation.shopId(),
            invitation.email(),
            invitation.roleCode(),
            invitation.tokenHash(),
            "REVOKED",
            invitation.invitedBy(),
            invitation.expiresAt(),
            invitation.acceptedAt(),
            invitation.createdAt()
        ));
    }

    @Transactional(noRollbackFor = BusinessRuleException.class)
    public AcceptedInvitationResult acceptInvitation(UUID actorUserId, String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessRuleException("INVALID_INVITATION_TOKEN", "Mã lời mời không hợp lệ");
        }

        String tokenHash = TokenHashUtils.hashSha256(rawToken.trim());
        ShopInvitation invitation = invitationRepository.findByTokenHash(tokenHash)
            .orElseThrow(() -> new ResourceNotFoundException("INVITATION_NOT_FOUND", "Lời mời không tồn tại hoặc đã không còn hiệu lực"));

        Instant now = Instant.now(clock);
        if (!invitation.isPending()) {
            throw new BusinessRuleException("INVITATION_NOT_PENDING", "Lời mời này đã được sử dụng hoặc thu hồi");
        }

        if (invitation.isExpired(now)) {
            invitationRepository.save(new ShopInvitation(
                invitation.id(),
                invitation.shopId(),
                invitation.email(),
                invitation.roleCode(),
                invitation.tokenHash(),
                "EXPIRED",
                invitation.invitedBy(),
                invitation.expiresAt(),
                invitation.acceptedAt(),
                invitation.createdAt()
            ));
            throw new BusinessRuleException("INVITATION_EXPIRED", "Lời mời đã hết hạn");
        }

        AppUser actor = appUserRepository.findById(actorUserId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "Không tìm thấy tài khoản người dùng"));

        if (!actor.getEmail().equalsIgnoreCase(invitation.email())) {
            throw new ForbiddenException("INVITATION_EMAIL_MISMATCH", "Lời mời này được gửi cho địa chỉ email khác");
        }

        Shop shop = shopRepository.findById(invitation.shopId())
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
        if (shop.status() == ShopStatus.SUSPENDED) {
            throw new ForbiddenException("SHOP_SUSPENDED", "Cửa hàng hiện đang bị tạm khóa, không thể nhận lời mời");
        }

        ShopRole role = shopRoleRepository.findByShopIdAndCode(shop.id(), invitation.roleCode())
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_ROLE_NOT_FOUND", "Không tìm thấy vai trò " + invitation.roleCode()));

        var existingMembershipOpt = membershipRepository.findByShopIdAndUserId(shop.id(), actorUserId);
        if (existingMembershipOpt.isPresent()) {
            ShopMembership existing = existingMembershipOpt.get();
            if (!"ACTIVE".equals(existing.status())) {
                enforceStaffLimitForNewActiveMember(shop.id());
            }
            membershipRepository.save(new ShopMembership(
                existing.id(),
                shop.id(),
                actorUserId,
                role.id(),
                "ACTIVE",
                existing.joinedAt() != null ? existing.joinedAt() : now
            ));
        } else {
            enforceStaffLimitForNewActiveMember(shop.id());
            membershipRepository.save(new ShopMembership(
                null,
                shop.id(),
                actorUserId,
                role.id(),
                "ACTIVE",
                now
            ));
        }

        invitationRepository.save(new ShopInvitation(
            invitation.id(),
            invitation.shopId(),
            invitation.email(),
            invitation.roleCode(),
            invitation.tokenHash(),
            "ACCEPTED",
            invitation.invitedBy(),
            invitation.expiresAt(),
            now,
            invitation.createdAt()
        ));

        return new AcceptedInvitationResult(shop, role.code());
    }

    private ShopRoleCode parseAssignableRole(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            throw new BusinessRuleException("INVALID_ROLE_CODE", "Vai trò không được để trống");
        }
        String normalized = roleCode.trim().toUpperCase(Locale.ROOT);
        if ("SHOP_MANAGER".equals(normalized)) {
            normalized = "MANAGER";
        } else if ("SHOP_STAFF".equals(normalized)) {
            normalized = "STAFF";
        }
        if ("MANAGER".equals(normalized)) {
            return ShopRoleCode.MANAGER;
        }
        if ("STAFF".equals(normalized)) {
            return ShopRoleCode.STAFF;
        }
        throw new BusinessRuleException("INVALID_ROLE_CODE", "Chỉ hỗ trợ gán vai trò MANAGER hoặc STAFF");
    }

    private void enforceStaffLimitForInvitation(UUID shopId, Instant now) {
        shopProvisioningPort.findShopQuota(shopId).ifPresent(quota -> {
            if (quota.staffLimit() >= 0) {
                long pendingCount = invitationRepository.countPendingActiveByShopId(shopId, now);
                if (quota.staffUsed() + pendingCount >= quota.staffLimit()) {
                    throw new BusinessRuleException(
                        "STAFF_LIMIT_REACHED",
                        "Cửa hàng đã đạt giới hạn nhân viên của gói hiện tại (" + quota.staffLimit() + " nhân viên)"
                    );
                }
            }
        });
    }

    private void enforceStaffLimitForNewActiveMember(UUID shopId) {
        shopProvisioningPort.findShopQuota(shopId).ifPresent(quota -> {
            if (quota.staffLimit() >= 0 && quota.staffUsed() >= quota.staffLimit()) {
                throw new BusinessRuleException(
                    "STAFF_LIMIT_REACHED",
                    "Cửa hàng đã đạt giới hạn nhân viên của gói hiện tại (" + quota.staffLimit() + " nhân viên)"
                );
            }
        });
    }
}
