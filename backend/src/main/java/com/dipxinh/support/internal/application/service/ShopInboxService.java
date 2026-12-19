package com.dipxinh.support.internal.application.service;

import com.dipxinh.identity.api.ShopRoleCode;
import com.dipxinh.identity.api.TenantGuard;
import com.dipxinh.shared.exception.BusinessRuleException;
import com.dipxinh.shared.exception.ResourceNotFoundException;
import com.dipxinh.support.internal.application.port.out.ChatConversationRepository;
import com.dipxinh.support.internal.application.port.out.ChatEventStreamPort;
import com.dipxinh.support.internal.application.port.out.ChatMessageRepository;
import com.dipxinh.support.internal.domain.ChatAiMode;
import com.dipxinh.support.internal.domain.ChatConversation;
import com.dipxinh.support.internal.domain.ChatMessage;
import com.dipxinh.support.internal.domain.ChatSenderType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class ShopInboxService {

    private static final int MAX_PREVIEW_LEN = 260;

    private final TenantGuard tenantGuard;
    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final ChatEventStreamPort eventStreamPort;
    private final Clock clock;

    public ShopInboxService(
        TenantGuard tenantGuard,
        ChatConversationRepository conversationRepository,
        ChatMessageRepository messageRepository,
        ChatEventStreamPort eventStreamPort,
        Clock clock
    ) {
        this.tenantGuard = tenantGuard;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.eventStreamPort = eventStreamPort;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ChatConversation> listConversations(UUID shopId, UUID actorUserId, String filter) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        return conversationRepository.findAllByShopId(shopId, filter);
    }

    @Transactional(readOnly = true)
    public int getUnreadCount(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        return conversationRepository.countUnreadForShop(shopId);
    }

    @Transactional
    public List<ChatMessage> listMessagesAndMarkRead(UUID shopId, UUID actorUserId, UUID conversationId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ChatConversation conv = requireConversation(shopId, conversationId);
        if (conv.unreadForShop() > 0) {
            ChatConversation read = conversationRepository.save(new ChatConversation(
                conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
                conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), conv.status(),
                conv.aiMode(), conv.aiSummary(), conv.aiTurnsUsed(), conv.lastMessagePreview(),
                conv.lastMessageAt(), 0, conv.unreadForCustomer(),
                conv.createdAt(), Instant.now(clock)
            ));
            eventStreamPort.publishToShop(shopId, "conversation.updated", read);
        }
        return messageRepository.findAllByConversationId(conv.id());
    }

    @Transactional
    public ChatMessage sendStaffReply(
        UUID shopId,
        UUID actorUserId,
        UUID conversationId,
        String body,
        List<String> attachments
    ) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ChatConversation conv = requireConversation(shopId, conversationId);

        String text = body != null ? body.trim() : "";
        List<String> safeAttachments = sanitizeAttachments(attachments);
        if (text.isEmpty() && safeAttachments.isEmpty()) {
            throw new BusinessRuleException("EMPTY_MESSAGE", "Vui lòng nhập nội dung phản hồi.");
        }

        Instant now = Instant.now(clock);
        ChatMessage savedMsg = messageRepository.save(new ChatMessage(
            UUID.randomUUID(),
            conv.id(),
            shopId,
            ChatSenderType.SHOP_STAFF,
            actorUserId,
            text,
            safeAttachments,
            List.of(),
            Map.of(),
            now
        ));

        String preview = !text.isEmpty()
            ? text.substring(0, Math.min(MAX_PREVIEW_LEN, text.length()))
            : "[Ảnh từ shop]";

        // STRICT INVARIANT: Staff reply automatically switches ai_mode -> HUMAN_HANDOFF
        ChatConversation updatedConv = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
            conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), ChatConversation.STATUS_OPEN,
            ChatAiMode.HUMAN_HANDOFF, conv.aiSummary(), conv.aiTurnsUsed(), preview,
            now, 0, conv.unreadForCustomer() + 1,
            conv.createdAt(), now
        ));

        eventStreamPort.publishToConversation(conv.id(), "message.created", savedMsg);
        eventStreamPort.publishToConversation(conv.id(), "conversation.updated", updatedConv);
        eventStreamPort.publishToShop(shopId, "message.created", savedMsg);
        eventStreamPort.publishToShop(shopId, "conversation.updated", updatedConv);
        return savedMsg;
    }

    @Transactional
    public ChatConversation updateAiMode(UUID shopId, UUID actorUserId, UUID conversationId, ChatAiMode aiMode) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ChatConversation conv = requireConversation(shopId, conversationId);
        ChatAiMode nextMode = aiMode != null ? aiMode : ChatAiMode.HUMAN_HANDOFF;
        Instant now = Instant.now(clock);
        ChatConversation saved = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
            conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), conv.status(),
            nextMode, conv.aiSummary(), conv.aiTurnsUsed(), conv.lastMessagePreview(),
            conv.lastMessageAt(), conv.unreadForShop(), conv.unreadForCustomer(),
            conv.createdAt(), now
        ));
        eventStreamPort.publishToConversation(conv.id(), "conversation.updated", saved);
        eventStreamPort.publishToShop(shopId, "conversation.updated", saved);
        return saved;
    }

    @Transactional
    public ChatConversation updateStatus(UUID shopId, UUID actorUserId, UUID conversationId, String status) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
        ChatConversation conv = requireConversation(shopId, conversationId);
        String nextStatus = ChatConversation.STATUS_RESOLVED.equalsIgnoreCase(status)
            ? ChatConversation.STATUS_RESOLVED
            : ChatConversation.STATUS_OPEN;
        Instant now = Instant.now(clock);
        ChatConversation saved = conversationRepository.save(new ChatConversation(
            conv.id(), conv.shopId(), conv.customerUserId(), conv.customerProfileId(),
            conv.visitorTokenHash(), conv.guestName(), conv.guestPhone(), nextStatus,
            conv.aiMode(), conv.aiSummary(), conv.aiTurnsUsed(), conv.lastMessagePreview(),
            conv.lastMessageAt(), conv.unreadForShop(), conv.unreadForCustomer(),
            conv.createdAt(), now
        ));
        eventStreamPort.publishToConversation(conv.id(), "conversation.updated", saved);
        eventStreamPort.publishToShop(shopId, "conversation.updated", saved);
        return saved;
    }

    public void authorizeShopStream(UUID shopId, UUID actorUserId) {
        tenantGuard.requireRoleAllowingSuspendedSettlement(shopId, actorUserId, ShopRoleCode.STAFF);
    }

    private ChatConversation requireConversation(UUID shopId, UUID conversationId) {
        return conversationRepository.findByShopIdAndId(shopId, conversationId)
            .orElseThrow(() -> new ResourceNotFoundException("CONVERSATION_NOT_FOUND", "Không tìm thấy cuộc trò chuyện"));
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
}
