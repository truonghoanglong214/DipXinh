package com.dipxinh.support;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.support.internal.application.dto.AiClientDtos.StylistReplyResult;
import com.dipxinh.support.internal.application.port.out.AiServicePort;
import com.dipxinh.support.internal.application.port.out.ChatConversationRepository;
import com.dipxinh.support.internal.application.port.out.ChatEventStreamPort;
import com.dipxinh.support.internal.application.port.out.ChatMessageRepository;
import com.dipxinh.support.internal.application.port.out.SupportMediaStoragePort;
import com.dipxinh.support.internal.application.service.StorefrontChatService;
import com.dipxinh.support.internal.domain.ChatAiMode;
import com.dipxinh.support.internal.domain.ChatConversation;
import com.dipxinh.support.internal.domain.ChatMessage;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StorefrontChatServiceTransactionTest {

    @Test
    void shouldInvokeAiOutsideDbTransactionAndPublishSseOnlyAfterCommit() {
        UUID shopId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        UUID customerUserId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-25T10:00:00Z");

        ShopDirectory shopDirectory = mock(ShopDirectory.class);
        CustomerDirectoryApi customerDirectoryApi = mock(CustomerDirectoryApi.class);
        CatalogQueryApi catalogQueryApi = mock(CatalogQueryApi.class);
        ChatConversationRepository conversationRepo = mock(ChatConversationRepository.class);
        ChatMessageRepository messageRepo = mock(ChatMessageRepository.class);
        ChatEventStreamPort ssePort = mock(ChatEventStreamPort.class);
        SupportMediaStoragePort mediaPort = mock(SupportMediaStoragePort.class);
        AiServicePort aiPort = mock(AiServicePort.class);
        ShopNotificationApi notifApi = mock(ShopNotificationApi.class);

        AtomicBoolean txActive = new AtomicBoolean(false);
        AtomicBoolean ssePublishedDuringTx = new AtomicBoolean(false);
        AtomicBoolean aiSawActiveTx = new AtomicBoolean(true);

        PlatformTransactionManager fakeTxManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                txActive.set(true);
                TransactionSynchronizationManager.initSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(true);
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                txActive.set(false);
                TransactionSynchronizationManager.setActualTransactionActive(false);
                var syncs = TransactionSynchronizationManager.getSynchronizations();
                TransactionSynchronizationManager.clearSynchronization();
                syncs.forEach(s -> s.afterCommit());
            }

            @Override
            public void rollback(TransactionStatus status) {
                txActive.set(false);
                TransactionSynchronizationManager.setActualTransactionActive(false);
                TransactionSynchronizationManager.clearSynchronization();
            }
        };

        doAnswer(inv -> {
            if (txActive.get()) {
                ssePublishedDuringTx.set(true);
            }
            return null;
        }).when(ssePort).publishToConversation(any(), any(), any());

        doAnswer(inv -> {
            if (txActive.get()) {
                ssePublishedDuringTx.set(true);
            }
            return null;
        }).when(ssePort).publishToShop(any(), any(), any());

        ShopDirectory.ShopOperationalInfo shop = new ShopDirectory.ShopOperationalInfo(
            shopId, "aurora", "Aurora", true, 24, 60,
            BigDecimal.ZERO, BigDecimal.ZERO,
            "Vietcombank 123456 AURORA", "09:00-21:00", "Asia/Ho_Chi_Minh",
            null, true, "Nhẹ nhàng", 500
        );
        ChatConversation conv = new ChatConversation(
            convId, shopId, customerUserId, null, null, "Lan", "0901234567",
            ChatConversation.STATUS_OPEN, ChatAiMode.AI_ACTIVE, null, 0, null,
            now, 0, 0, now, now
        );

        when(shopDirectory.findActiveStorefrontOperationalBySlug("aurora")).thenReturn(Optional.of(shop));
        when(conversationRepo.findForUpdateByShopIdAndId(shopId, convId)).thenReturn(Optional.of(conv));
        when(conversationRepo.findByShopIdAndId(shopId, convId)).thenReturn(Optional.of(conv));
        when(conversationRepo.save(any(ChatConversation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepo.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        when(messageRepo.countAiMessagesByShopSince(any(), any())).thenReturn(0L);
        when(messageRepo.findAllByConversationId(convId)).thenReturn(List.of());
        when(aiPort.isEnabled()).thenReturn(true);
        when(aiPort.generateStylistReply(any())).thenAnswer(inv -> {
            aiSawActiveTx.set(TransactionSynchronizationManager.isActualTransactionActive() || txActive.get());
            return new StylistReplyResult("Dạ shop có sẵn ạ!", List.of(), false, "Hỏi mẫu", List.of(), "gemini-2.5-flash");
        });

        StorefrontChatService service = new StorefrontChatService(
            shopDirectory, customerDirectoryApi, catalogQueryApi, conversationRepo, messageRepo,
            ssePort, mediaPort, aiPort, notifApi, new TransactionTemplate(fakeTxManager),
            Clock.fixed(now, ZoneOffset.UTC)
        );

        service.sendCustomerMessage("aurora", convId, customerUserId, null, "Còn áo dài không?", List.of(), "127.0.0.1");

        assertFalse(aiSawActiveTx.get(), "AI Stylist MUST be called outside any active DB transaction");
        assertFalse(ssePublishedDuringTx.get(), "SSE events MUST only fire after transaction commit");
        verify(messageRepo, times(2)).save(any(ChatMessage.class));
        verify(ssePort, atLeast(2)).publishToConversation(eq(convId), anyString(), any());
    }
}
