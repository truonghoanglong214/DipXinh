package com.dipxinh.support.internal.application.service;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ForbiddenException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.shared.util.PhoneNormalizer;
import com.dipxinh.shared.util.SlidingWindowIpRateLimiter;
import com.dipxinh.shared.util.TrackingTokenUtils;
import com.dipxinh.support.internal.application.dto.AiClientDtos.UploadedSupportMedia;
import com.dipxinh.support.internal.application.port.out.ChatConversationRepository;
import com.dipxinh.support.internal.application.port.out.ChatEventStreamPort;
import com.dipxinh.support.internal.application.port.out.ChatMessageRepository;
import com.dipxinh.support.internal.application.port.out.SupportMediaStoragePort;
import com.dipxinh.support.internal.domain.ChatAiMode;
import com.dipxinh.support.internal.domain.ChatConversation;
import com.dipxinh.support.internal.domain.ChatMessage;
import com.dipxinh.support.internal.domain.ChatSenderType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class StorefrontChatService {

    private static final long MAX_CHAT_IMAGE_BYTES = 3L * 1024 * 1024;
    private static final int MAX_PREVIEW_LEN = 260;

    private final SlidingWindowIpRateLimiter createLimiter = new SlidingWindowIpRateLimiter(20, Duration.ofMinutes(10));
    private final SlidingWindowIpRateLimiter mediaLimiter = new SlidingWindowIpRateLimiter(15, Duration.ofMinutes(10));

    public record StartConversationResult(
        ChatConversation conversation,
        String visitorToken
    ) {}

    private final ShopDirectory shopDirectory;
    private final CustomerDirectoryApi customerDirectoryApi;
    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatEventStreamPort eventStreamPort;
    private final SupportMediaStoragePort mediaStoragePort;
    private final ShopNotificationApi shopNotificationApi;
    private final Clock clock;

    public StorefrontChatService(
        ShopDirectory shopDirectory,
        CustomerDirectoryApi customerDirectoryApi,
        ChatConversationRepository conversationRepository,
        ChatMessageRepository messageRepository,
        ChatEventStreamPort eventStreamPort,
        SupportMediaStoragePort mediaStoragePort,
        ShopNotificationApi shopNotificationApi,
        Clock clock
    ) {
        this.shopDirectory = shopDirectory;
        this.customerDirectoryApi = customerDirectoryApi;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.eventStreamPort = eventStreamPort;
        this.mediaStoragePort = mediaStoragePort;
        this.shopNotificationApi = shopNotificationApi;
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
        eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved);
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

    @Transactional
    public ChatMessage sendCustomerMessage(
        String shopSlug,
        UUID conversationId,
        UUID authenticatedUserId,
        String visitorToken,
        String body,
        List<String> attachments
    ) {
        ShopDirectory.ShopOperationalInfo shop = requireStorefrontShop(shopSlug);
        ChatConversation conv = requireAuthorizedConversation(shop.id(), conversationId, authenticatedUserId, visitorToken);

        String text = body != null ? body.trim() : "";
        List<String> safeAttachments = sanitizeAttachments(attachments);
        if (text.isEmpty() && safeAttachments.isEmpty()) {
            throw new BusinessRuleException("EMPTY_MESSAGE", "Vui lòng nhập nội dung tin nhắn hoặc chọn ảnh.");
        }
        if (text.length() > 2000) {
            throw new BusinessRuleException("MESSAGE_TOO_LONG", "Tin nhắn tối đa 2000 ký tự.");
        }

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
        ChatConversation updatedConv = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
            conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), ChatConversation.STATUS_OPEN,
            conv.aiMode(), conv.aiSummary(), conv.aiTurnsUsed(), preview,
            now, conv.unreadForShop() + 1, 0,
            conv.createdAt(), now
        ));

        eventStreamPort.publishToConversation(conv.id(), "message.created", savedMsg);
        eventStreamPort.publishToShop(shop.id(), "message.created", savedMsg);
        eventStreamPort.publishToShop(shop.id(), "conversation.updated", updatedConv);

        notifyShopNewCustomerMessage(shop.id(), updatedConv, preview);
        return savedMsg;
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
        eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved);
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

        eventStreamPort.publishToConversation(conv.id(), "message.created", sysMsg);
        eventStreamPort.publishToConversation(conv.id(), "conversation.updated", saved);
        eventStreamPort.publishToShop(shop.id(), "conversation.updated", saved);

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
