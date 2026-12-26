package com.dipxinh.support.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import com.dipxinh.shared.util.TrackingTokenUtils;
import com.dipxinh.support.internal.application.dto.AiClientDtos.*;
import com.dipxinh.support.internal.application.port.out.*;
import com.dipxinh.support.internal.domain.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class StorefrontChatService {

    private static final Logger log = LoggerFactory.getLogger(StorefrontChatService.class);
    private static final long MAX_CHAT_IMAGE_BYTES = 3L * 1024 * 1024;
    private static final int MAX_PREVIEW_LEN = 260;
    private static final int MAX_AI_TURNS_PER_CONVERSATION = 20;
    private static final int MAX_HISTORY_SENT_TO_AI = 12;
    private static final Duration AI_INFLIGHT_LOCK_DURATION = Duration.ofSeconds(60);

    private final SlidingWindowIpRateLimiter createLimiter = new SlidingWindowIpRateLimiter(20, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter mediaLimiter = new SlidingWindowIpRateLimiter(15, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter messageIpLimiter = new SlidingWindowIpRateLimiter(20, Duration.ofMinutes(2));
    private final SlidingWindowIpRateLimiter messageConversationLimiter = new SlidingWindowIpRateLimiter(8, Duration.ofMinutes(1));
    private final SlidingWindowIpRateLimiter guestAiDailyIpLimiter = new SlidingWindowIpRateLimiter(40, Duration.ofHours(24));

    public record StartConversationResult(
        ChatConversation conversation,
        String visitorToken
    ) {}

    private final ShopDirectory shopDirectory;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final CatalogQueryApi catalogQueryApi;
    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatEventStreamPort eventStreamPort;
    private final SupportMediaStoragePort mediaStoragePort;
    private final AiServicePort aiServicePort;
    private final ShopNotificationApi shopNotificationApi;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;

    public StorefrontChatService(
        ShopDirectory shopDirectory,
        CustomerDirectoryApi customerDirectoryApi,
        CatalogQueryApi catalogQueryApi,
        ChatConversationRepository conversationRepository,
        ChatMessageRepository messageRepository,
        ChatEventStreamPort eventStreamPort,
        SupportMediaStoragePort mediaStoragePort,
        AiServicePort aiServicePort,
        ShopNotificationApi shopNotificationApi,
        TransactionTemplate transactionTemplate,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.customerDirectoryApi = customerDirectoryApi;
        this.catalogQueryApi = catalogQueryApi;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.eventStreamPort = eventStreamPort;
        this.mediaStoragePort = mediaStoragePort;
        this.aiServicePort = aiServicePort;
        this.shopNotificationApi = shopNotificationApi;
        this.transactionTemplate = transactionTemplate;
        this.clock = clock;
    }

    @Transactional
    public StartConversationResult startOrResumeConversation(
        String shopSlug,
        UUID authenticatedUserId,
        String guestName,
        String guestPhone,
        String clientIp
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        Instant now = Instant.now(clock);

        if (authenticatedUserId != null) {
            Optional<ChatConversation> existing = conversationRepository
                .findLatestOpenByShopIdAndCustomerUserId(shop.id(), authenticatedUserId);
            if (existing.isPresent()) {
                return new StartConversationResult(existing.get(), null);
            }
        } else {
            createLimiter.enforce(clientIp, now, "CHAT_RATE_LIMIT", "Bạn tạo quá nhiều hội thoại. Vui lòng thử lại sau ít phút.");
        }

        String rawVisitorToken = authenticatedUserId == null ? TrackingTokenUtils.generateRawToken() : null;
        String tokenHash = rawVisitorToken != null ? TrackingTokenUtils.sha256Hex(rawVisitorToken) : null;
        String normPhone = PhoneNormalizer.normalize(guestPhone);
        String cleanName = trimOrNull(guestName, 120);

        UUID customerProfileId = null;
        if (authenticatedUserId != null && cleanName != null && normPhone != null) {
            customerProfileId = customerDirectoryApi
                .findOrCreateStorefrontCustomer(shop.id(), authenticatedUserId, cleanName, normPhone, null)
                .id();
        } else if (cleanName != null && normPhone != null) {
            customerProfileId = customerDirectoryApi
                .findOrCreateGuestCustomer(shop.id(), cleanName, normPhone, null)
                .id();
        }

        ChatAiMode initialMode = shop.aiStylistEnabled() ? ChatAiMode.AI_ACTIVE : ChatAiMode.AI_DISABLED;
        ChatConversation conversation = new ChatConversation(
            UUID.randomUUID(),
            shop.id(),
            authenticatedUserId,
            customerProfileId,
            tokenHash,
            cleanName,
            normPhone,
            ChatConversation.STATUS_OPEN,
            initialMode,
            null,
            0,
            null,
            now,
            0,
            0,
            now,
            now
        );
        ChatConversation saved = conversationRepository.save(conversation);
        AfterCommitSupport.runAfterCommit(() -> eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved));
        return new StartConversationResult(saved, rawVisitorToken);
    }

    @Transactional(readOnly = true)
    public UUID resolveAuthorizedConversationId(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        ChatConversation conv = requireAuthorizedConversation(shop.id(), conversationId, authenticatedUserId, visitorToken);
        return conv.id();
    }

    @Transactional
    public List<ChatMessage> listMessages(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        ChatConversation conv = requireAuthorizedConversation(shop.id(), conversationId, authenticatedUserId, visitorToken);
        if (conv.unreadForCustomer() > 0) {
            conversationRepository.save(new ChatConversation(
                conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
                conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), conv.status(),
                conv.aiMode(), conv.aiSummary(), conv.aiTurnsUsed(), conv.lastMessagePreview(),
                conv.lastMessageAt(), conv.unreadForShop(), 0,
                conv.createdAt(), Instant.now(clock)
            ));
        }
        return messageRepository.findAllByConversationId(conv.id());
    }

    private record PersistedCustomerTurn(
        ShopDirectory.ShopOperationalInfo shop,
        ChatConversation conversation,
        ChatMessage message,
        String preview,
        Instant now,
        boolean aiReserved
    ) {}

    /**
     * Intentionally NOT @Transactional: persists the customer message AND atomically reserves
     * an AI turn slot under a row lock in a short transaction (publishing SSE after commit),
     * invokes the external Gemini API OUTSIDE any DB transaction to prevent HikariCP pool
     * starvation, and persists the AI reply (or rolls back the reserved slot) in a second short transaction.
     */
    public ChatMessage sendCustomerMessage(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken,
        String body,
        List<String> attachments,
        String clientIp
    ) {
        String text = body != null ? body.trim() : "";
        List<String> safeAttachments = sanitizeAttachments(attachments);
        if (text.isEmpty() && safeAttachments.isEmpty()) {
            throw new BusinessRuleException("EMPTY_MESSAGE", "Vui lòng nhập nội dung tin nhắn hoặc chọn ảnh.");
        }
        if (text.length() > 2000) {
            throw new BusinessRuleException("MESSAGE_TOO_LONG", "Tin nhắn tối đa 2000 ký tự.");
        }

        Instant requestNow = Instant.now(clock);
        messageIpLimiter.enforce(clientIp, requestNow, "CHAT_MESSAGE_RATE_LIMIT", "Bạn gửi tin nhắn quá nhanh. Vui lòng thử lại sau ít phút.");
        messageConversationLimiter.enforce(
            conversationId != null ? conversationId.toString() : null,
            requestNow,
            "CHAT_CONVERSATION_RATE_LIMIT",
            "Bạn gửi tin nhắn liên tục quá nhanh trong hội thoại này. Vui lòng chờ giây lát."
        );

        PersistedCustomerTurn turn = transactionTemplate.execute(status -> {
            ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
            ChatConversation conv = requireAuthorizedConversationForUpdate(shop.id(), conversationId, authenticatedUserId, visitorToken);

            Instant now = Instant.now(clock);
            ChatMessage savedMsg = messageRepository.save(new ChatMessage(
                UUID.randomUUID(),
                conv.id(),
                shop.id(),
                ChatSenderType.CUSTOMER,
                authenticatedUserId,
                text,
                safeAttachments,
                List.of(),
                Map.of(),
                now
            ));

            String preview = !text.isEmpty()
                ? text.substring(0, Math.min(MAX_PREVIEW_LEN, text.length()))
                : "[Ảnh phong cách]";

            boolean aiReserved = canReserveAiTurn(shop, conv, authenticatedUserId, clientIp, now);
            int nextTurns = aiReserved ? conv.aiTurnsUsed() + 1 : conv.aiTurnsUsed();
            Instant nextInflight = aiReserved ? now.plus(AI_INFLIGHT_LOCK_DURATION) : conv.aiInflightUntil();

            ChatConversation updatedConv = conversationRepository.save(new ChatConversation(
                conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
                conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), ChatConversation.STATUS_OPEN,
                conv.aiMode(), conv.aiSummary(), nextTurns, nextInflight, preview,
                now, conv.unreadForShop() + 1, 0,
                conv.createdAt(), now
            ));

            AfterCommitSupport.runAfterCommit(() -> {
                eventStreamPort.publishToConversation(conv.id(), "message.created", savedMsg);
                eventStreamPort.publishToShop(shop.id(), "message.created", savedMsg);
                eventStreamPort.publishToShop(shop.id(), "conversation.updated", updatedConv);
            });
            return new PersistedCustomerTurn(shop, updatedConv, savedMsg, preview, now, aiReserved);
        });

        boolean aiHandled = turn.aiReserved() && tryInvokeAiStylist(turn.shop(), turn.conversation(), turn.message(), turn.now());
        if (!aiHandled) {
            transactionTemplate.executeWithoutResult(status ->
                notifyShopNewCustomerMessage(turn.shop().id(), turn.conversation(), turn.preview())
            );
        }
        return turn.message();
    }

    private boolean canReserveAiTurn(
        ShopDirectory.ShopOperationalInfo shop,
        ChatConversation conv,
        UUID authenticatedUserId,
        String clientIp,
        Instant now
    ) {
        if (!aiServicePort.isEnabled()
            || !shop.aiStylistEnabled()
            || conv.aiMode() != ChatAiMode.AI_ACTIVE
            || conv.aiTurnsUsed() >= MAX_AI_TURNS_PER_CONVERSATION) {
            return false;
        }
        if (conv.aiInflightUntil() != null && conv.aiInflightUntil().isAfter(now)) {
            return false;
        }
        Instant monthStart = now.atZone(ZoneOffset.UTC).withDayOfMonth(1).toLocalDate()
            .atStartOfDay(ZoneOffset.UTC).toInstant();
        long usedThisMonth = messageRepository.countAiMessagesByShopSince(shop.id(), monthStart);
        if (shop.aiMonthlyTurnLimit() > 0 && usedThisMonth >= shop.aiMonthlyTurnLimit()) {
            return false;
        }
        if (authenticatedUserId == null && !guestAiDailyIpLimiter.tryAcquire(clientIp, now)) {
            return false;
        }
        return true;
    }

    private boolean tryInvokeAiStylist(
        ShopDirectory.ShopOperationalInfo shop,
        ChatConversation conv,
        ChatMessage latestCustomerMsg,
        Instant now
    ) {
        try {
            List<ChatMessage> fullHistory = messageRepository.findAllByConversationId(conv.id());
            int fromIdx = Math.max(0, fullHistory.size() - MAX_HISTORY_SENT_TO_AI);
            List<ChatTurnPayload> turns = fullHistory.subList(fromIdx, fullHistory.size()).stream()
                .map(m -> new ChatTurnPayload(m.senderType().name(), m.body()))
                .toList();

            List<InlineImage> images = new ArrayList<>();
            if (latestCustomerMsg.attachments() != null && !latestCustomerMsg.attachments().isEmpty()) {
                mediaStoragePort.readInlineImageIfSafe(latestCustomerMsg.attachments().get(0), MAX_CHAT_IMAGE_BYTES)
                    .ifPresent(images::add);
            }

            // External LLM call runs strictly OUTSIDE any DB transaction
            StylistReplyResult aiResult = aiServicePort.generateStylistReply(new StylistReplyRequest(
                shop.id().toString(),
                shop.name(),
                shop.aiStylistPersona(),
                now.atZone(ZoneOffset.UTC).toLocalDate().toString(),
                turns,
                images
            ));
            if (aiResult == null || aiResult.replyText() == null || aiResult.replyText().isBlank()) {
                releaseReservedAiTurn(shop.id(), conv.id());
                return false;
            }

            transactionTemplate.executeWithoutResult(status -> {
                ChatConversation locked = conversationRepository.findForUpdateByShopIdAndId(shop.id(), conv.id())
                    .orElse(conv);
                List<StylistProductCard> verifiedCards = filterTenantValidCards(shop.id(), aiResult.cards());
                Instant replyTime = Instant.now(clock);
                Map<String, Object> meta = new LinkedHashMap<>();
                if (aiResult.model() != null) {
                    meta.put("model", aiResult.model());
                }
                if (aiResult.toolsCalled() != null && !aiResult.toolsCalled().isEmpty()) {
                    meta.put("toolsCalled", aiResult.toolsCalled());
                }

                ChatMessage aiMsg = messageRepository.save(new ChatMessage(
                    UUID.randomUUID(),
                    locked.id(),
                    shop.id(),
                    ChatSenderType.AI_STYLIST,
                    null,
                    aiResult.replyText().trim(),
                    List.of(),
                    verifiedCards,
                    meta,
                    replyTime
                ));

                ChatAiMode nextMode = aiResult.handoffSuggested() ? ChatAiMode.HUMAN_HANDOFF : locked.aiMode();
                String nextSummary = aiResult.conversationSummary() != null && !aiResult.conversationSummary().isBlank()
                    ? aiResult.conversationSummary().trim()
                    : locked.aiSummary();
                String aiPreview = aiResult.replyText().trim();
                if (aiPreview.length() > MAX_PREVIEW_LEN) {
                    aiPreview = aiPreview.substring(0, MAX_PREVIEW_LEN);
                }

                ChatConversation afterAi = conversationRepository.save(new ChatConversation(
                    locked.id(), locked.shopId(), locked.customerUserId(), locked.customerProfileId(),
                    locked.visitorTokenHash(), locked.guestName(), locked.guestPhone(), ChatConversation.STATUS_OPEN,
                    nextMode, nextSummary, locked.aiTurnsUsed(), null, aiPreview,
                    replyTime, aiResult.handoffSuggested() ? locked.unreadForShop() : Math.max(0, locked.unreadForShop() - 1),
                    locked.unreadForCustomer() + 1,
                    locked.createdAt(), replyTime
                ));

                AfterCommitSupport.runAfterCommit(() -> {
                    eventStreamPort.publishToConversation(locked.id(), "message.created", aiMsg);
                    eventStreamPort.publishToConversation(locked.id(), "conversation.updated", afterAi);
                    eventStreamPort.publishToShop(shop.id(), "message.created", aiMsg);
                    eventStreamPort.publishToShop(shop.id(), "conversation.updated", afterAi);
                });

                if (aiResult.handoffSuggested()) {
                    shopNotificationApi.notifyShopStaff(
                        shop.id(),
                        "CHAT_HANDOFF_REQUESTED",
                        locked.id(),
                        Map.of(
                            "conversationId", locked.id().toString(),
                            "customerName", locked.guestName() != null ? locked.guestName() : "Khách hàng"
                        )
                    );
                }
            });
            return true;
        } catch (Exception ex) {
            log.warn("AI Stylist failed gracefully for shop={} conv={}: {}", shop.id(), conv.id(), ex.getMessage());
            releaseReservedAiTurn(shop.id(), conv.id());
            return false;
        }
    }

    private void releaseReservedAiTurn(UUID shopId, UUID conversationId) {
        transactionTemplate.executeWithoutResult(status ->
            conversationRepository.findForUpdateByShopIdAndId(shopId, conversationId).ifPresent(locked -> {
                Instant now = Instant.now(clock);
                conversationRepository.save(new ChatConversation(
                    locked.id(), locked.shopId(), locked.customerUserId(), locked.customerProfileId(),
                    locked.visitorTokenHash(), locked.guestName(), locked.guestPhone(), locked.status(),
                    locked.aiMode(), locked.aiSummary(), Math.max(0, locked.aiTurnsUsed() - 1), null,
                    locked.lastMessagePreview(), locked.lastMessageAt(),
                    locked.unreadForShop(), locked.unreadForCustomer(),
                    locked.createdAt(), now
                ));
            })
        );
    }

    private List<StylistProductCard> filterTenantValidCards(UUID shopId, List<StylistCardPayload> rawCards) {
        if (rawCards == null || rawCards.isEmpty()) {
            return List.of();
        }
        Set<String> validProductIds = catalogQueryApi.findPublishedProductsByShop(shopId).stream()
            .map(p -> p.productId().toString())
            .collect(Collectors.toSet());
        List<StylistProductCard> safe = new ArrayList<>();
        for (StylistCardPayload c : rawCards) {
            if (c == null || c.productId() == null || !validProductIds.contains(c.productId())) {
                continue;
            }
            safe.add(new StylistProductCard(
                c.productId(), c.variantId(), c.title(), c.imageUrl(),
                c.sizeLabel(), c.colorLabel(), c.priceLabel(), c.availabilityLabel(), c.reason()
            ));
            if (safe.size() >= 5) {
                break;
            }
        }
        return safe;
    }

    @Transactional
    public ChatConversation updateGuestContact(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken,
        String guestName,
        String guestPhone
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        ChatConversation conv = requireAuthorizedConversation(shop.id(), conversationId, authenticatedUserId, visitorToken);

        String cleanName = trimOrNull(guestName, 120);
        String normPhone = PhoneNormalizer.normalize(guestPhone);
        if (cleanName == null || normPhone == null) {
            throw new BusinessRuleException("INVALID_CONTACT", "Vui lòng nhập họ tên và số điện thoại hợp lệ.");
        }

        UUID profileId = conv.customerUserId() != null
            ? customerDirectoryApi.findOrCreateStorefrontCustomer(shop.id(), conv.customerUserId(), cleanName, normPhone, null).id()
            : customerDirectoryApi.findOrCreateGuestCustomer(shop.id(), cleanName, normPhone, null).id();

        Instant now = Instant.now(clock);
        ChatConversation saved = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), profileId,
            conv.visitorTokenHash(), cleanName, normPhone, conv.status(),
            conv.aiMode(), conv.aiSummary(), conv.aiTurnsUsed(), conv.lastMessagePreview(),
            conv.lastMessageAt(), conv.unreadForShop(), conv.unreadForCustomer(),
            conv.createdAt(), now
        ));
        AfterCommitSupport.runAfterCommit(() -> eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved));
        return saved;
    }

    @Transactional
    public ChatConversation requestHumanHandoff(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        ChatConversation conv = requireAuthorizedConversation(shop.id(), conversationId, authenticatedUserId, visitorToken);

        Instant now = Instant.now(clock);
        ChatConversation saved = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
            conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), ChatConversation.STATUS_OPEN,
            ChatAiMode.HUMAN_HANDOFF, conv.aiSummary(), conv.aiTurnsUsed(), "Khách yêu cầu gặp nhân viên shop",
            now, conv.unreadForShop() + 1, conv.unreadForCustomer(),
            conv.createdAt(), now
        ));

        ChatMessage sysMsg = messageRepository.save(new ChatMessage(
            UUID.randomUUID(),
            conv.id(),
            shop.id(),
            ChatSenderType.SYSTEM,
            null,
            "Đã chuyển yêu cầu tới nhân viên cửa hàng. Shop sẽ phản hồi bạn sớm nhất!",
            List.of(),
            List.of(),
            Map.of("reason", "CUSTOMER_REQUESTED_HANDOFF"),
            now
        ));

        AfterCommitSupport.runAfterCommit(() -> {
            eventStreamPort.publishToConversation(conv.id(), "message.created", sysMsg);
            eventStreamPort.publishToConversation(conv.id(), "conversation.updated", saved);
            eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved);
        });

        shopNotificationApi.notifyShopStaff(
            shop.id(),
            "CHAT_HANDOFF_REQUESTED",
            conv.id(),
            Map.of(
                "conversationId", conv.id().toString(),
                "customerName", conv.guestName() != null ? conv.guestName() : "Khách vãng lai"
            )
        );
        return saved;
    }

    public UploadedSupportMedia uploadChatImage(String shopSlug, String contentType, byte[] bytes, String clientIp) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        mediaLimiter.enforce(clientIp, Instant.now(clock), "CHAT_MEDIA_RATE_LIMIT", "Bạn tải ảnh quá nhanh. Vui lòng thử lại sau ít phút.");
        return mediaStoragePort.storeSupportImage(shop.id(), contentType, bytes, MAX_CHAT_IMAGE_BYTES);
    }

    ShopDirectory.ShopOperationalInfo requireStorefrontShop(String shopSlug) {
        return shopDirectory.findActiveStorefrontOperationalBySlug(shopSlug)
            .orElseThrow(() -> new ResourceNotFoundException("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng"));
    }

    ChatConversation requireAuthorizedConversation(
        UUID shopId,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        ChatConversation conv = conversationRepository.findByShopIdAndId(shopId, conversationId)
            .orElseThrow(() -> new ResourceNotFoundException("CONVERSATION_NOT_FOUND", "Không tìm thấy cuộc trò chuyện"));
        return assertAuthorizedConversation(conv, authenticatedUserId, visitorToken);
    }

    ChatConversation requireAuthorizedConversationForUpdate(
        UUID shopId,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        ChatConversation conv = conversationRepository.findForUpdateByShopIdAndId(shopId, conversationId)
            .orElseThrow(() -> new ResourceNotFoundException("CONVERSATION_NOT_FOUND", "Không tìm thấy cuộc trò chuyện"));
        return assertAuthorizedConversation(conv, authenticatedUserId, visitorToken);
    }

    private ChatConversation assertAuthorizedConversation(
        ChatConversation conv,
        UUID authenticatedUserId,
        String visitorToken
    ) {
        boolean userMatch = authenticatedUserId != null
            && conv.customerUserId() != null
            && conv.customerUserId().equals(authenticatedUserId);
        boolean tokenMatch = TrackingTokenUtils.matchesHash(visitorToken, conv.visitorTokenHash());

        if (!userMatch && !tokenMatch) {
            throw new ForbiddenException("CHAT_ACCESS_DENIED", "Bạn không có quyền truy cập cuộc trò chuyện này");
        }
        return conv;
    }

    private void notifyShopNewCustomerMessage(UUID shopId, ChatConversation conv, String preview) {
        shopNotificationApi.notifyShopStaff(
            shopId,
            "CHAT_NEW_CUSTOMER_MESSAGE",
            conv.id(),
            Map.of(
                "conversationId", conv.id().toString(),
                "customerName", conv.guestName() != null ? conv.guestName() : "Khách hàng",
                "preview", preview
            )
        );
    }

    private List<String> sanitizeAttachments(List<String> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return List.of();
        }
        return attachments.stream()
            .filter(Objects::nonNull)
            .map(String::trim)
            .filter(url -> url.startsWith("/uploads/"))
            .distinct()
            .limit(2)
            .toList();
    }

    private String trimOrNull(String raw, int maxLen) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}
