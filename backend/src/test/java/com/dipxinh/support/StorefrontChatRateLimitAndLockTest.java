package com.dipxinh.support;

import com.dipxinh.booking.api.CustomerDirectoryApi;
import com.dipxinh.catalog.api.CatalogQueryApi;
import com.dipxinh.identity.api.ShopDirectory;
import com.dipxinh.notification.api.ShopNotificationApi;
import com.dipxinh.shared.exception.TooManyRequestsException;
import com.dipxinh.shared.util.TrackingTokenUtils;
import com.dipxinh.support.internal.application.port.out.*;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class StorefrontChatRateLimitAndLockTest {

    private static final Instant NOW = Instant.parse("2026-12-26T10:00:00Z");

    private static TransactionTemplate noopTxTemplate() {
        return new TransactionTemplate(new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                TransactionSynchronizationManager.initSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(true);
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                var syncs = TransactionSynchronizationManager.getSynchronizations();
                TransactionSynchronizationManager.clearSynchronization();
                syncs.forEach(s -> s.afterCommit());
            }

            @Override
            public void rollback(TransactionStatus status) {
                TransactionSynchronizationManager.clearSynchronization();
            }
        });
    }

    private record Harness(
        StorefrontChatService service,
        UUID shopId,
        UUID convId,
        String rawVisitorToken,
        AtomicReference<ChatConversation> convState,
        AiServicePort aiPort,
        ShopNotificationApi notifApi
    ) {}

    private Harness createHarness(ChatConversation initialConv, String rawToken) {
        ShopDirectory shopDirectory = mock(ShopDirectory.class);
        ChatConversationRepository convRepo = mock(ChatConversationRepository.class);
        ChatMessageRepository msgRepo = mock(ChatMessageRepository.class);
        ChatEventStreamPort ssePort = mock(ChatEventStreamPort.class);
        SupportMediaStoragePort mediaPort = mock(SupportMediaStoragePort.class);
        AiServicePort aiPort = mock(AiServicePort.class);
        ShopNotificationApi notifApi = mock(ShopNotificationApi.class);

        AtomicReference<ChatConversation> state = new AtomicReference<>(initialConv);
        ShopDirectory.ShopOperationalInfo shop = new ShopDirectory.ShopOperationalInfo(
            initialConv.shopId(), "aurora", "Aurora", true, 24, 60,
            BigDecimal.ZERO, BigDecimal.ZERO, "VCB 123", "09:00-21:00", "Asia/Ho_Chi_Minh",
            null, true, "Thân thiện", 500
        );

        when(shopDirectory.findActiveStorefrontOperationalBySlug("aurora")).thenReturn(Optional.of(shop));
        when(convRepo.findForUpdateByShopIdAndId(initialConv.shopId(), initialConv.id()))
            .thenAnswer(inv -> Optional.of(state.get()));
        when(convRepo.findByShopIdAndId(initialConv.shopId(), initialConv.id()))
            .thenAnswer(inv -> Optional.of(state.get()));
        when(convRepo.save(any(ChatConversation.class))).thenAnswer(inv -> {
            ChatConversation updated = inv.getArgument(0);
            state.set(updated);
            return updated;
        });
        when(msgRepo.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        when(msgRepo.countAiMessagesByShopSince(any(), any())).thenReturn(0L);
        when(msgRepo.findAllByConversationId(initialConv.id())).thenReturn(List.of());
        when(aiPort.isEnabled()).thenReturn(true);

        StorefrontChatService service = new StorefrontChatService(
            shopDirectory, mock(CustomerDirectoryApi.class), mock(CatalogQueryApi.class),
            convRepo, msgRepo, ssePort, mediaPort, aiPort, notifApi,
            noopTxTemplate(), Clock.fixed(NOW, ZoneOffset.UTC)
        );
        return new Harness(service, initialConv.shopId(), initialConv.id(), rawToken, state, aiPort, notifApi);
    }

    @Test
    void enforcesPerConversationMessageRateLimit() {
        UUID shopId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        String token = TrackingTokenUtils.generateRawToken();
        ChatConversation conv = new ChatConversation(
            convId, shopId, null, null, TrackingTokenUtils.sha256Hex(token),
            "Khách", "0901234567", ChatConversation.STATUS_OPEN,
            ChatAiMode.AI_DISABLED, null, 0, null, NOW, 0, 0, NOW, NOW
        );
        Harness h = createHarness(conv, token);

        for (int i = 0; i < 8; i++) {
            h.service().sendCustomerMessage("aurora", convId, null, token, "Tin " + i, List.of(), "10.0.0.1");
        }
        assertThrows(TooManyRequestsException.class, () ->
            h.service().sendCustomerMessage("aurora", convId, null, token, "Spam", List.of(), "10.0.0.2")
        );
    }

    @Test
    void skipsConcurrentAiInvocationWhenInflightLockActive() {
        UUID shopId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        String token = TrackingTokenUtils.generateRawToken();
        ChatConversation conv = new ChatConversation(
            convId, shopId, null, null, TrackingTokenUtils.sha256Hex(token),
            "Khách", "0901234567", ChatConversation.STATUS_OPEN,
            ChatAiMode.AI_ACTIVE, null, 1, NOW.plusSeconds(45), null, NOW, 0, 0, NOW, NOW
        );
        Harness h = createHarness(conv, token);

        h.service().sendCustomerMessage("aurora", convId, null, token, "Tin song song", List.of(), "10.0.0.3");

        verify(h.aiPort(), never()).generateStylistReply(any());
        assertEquals(1, h.convState().get().aiTurnsUsed());
        verify(h.notifApi()).notifyShopStaff(eq(shopId), eq("CHAT_NEW_CUSTOMER_MESSAGE"), eq(convId), any());
    }

    @Test
    void rollsBackReservedTurnAndClearsInflightLockWhenAiThrows() {
        UUID shopId = UUID.randomUUID();
        UUID convId = UUID.randomUUID();
        String token = TrackingTokenUtils.generateRawToken();
        ChatConversation conv = new ChatConversation(
            convId, shopId, null, null, TrackingTokenUtils.sha256Hex(token),
            "Khách", "0901234567", ChatConversation.STATUS_OPEN,
            ChatAiMode.AI_ACTIVE, null, 3, null, null, NOW, 0, 0, NOW, NOW
        );
        Harness h = createHarness(conv, token);
        when(h.aiPort().generateStylistReply(any())).thenThrow(new RuntimeException("Gemini 503"));

        h.service().sendCustomerMessage("aurora", convId, null, token, "Có váy đỏ không?", List.of(), "10.0.0.4");

        assertEquals(3, h.convState().get().aiTurnsUsed(), "Reserved AI turn must be rolled back on failure");
        assertNull(h.convState().get().aiInflightUntil(), "Inflight lock must be cleared on failure");
        verify(h.notifApi()).notifyShopStaff(eq(shopId), eq("CHAT_NEW_CUSTOMER_MESSAGE"), eq(convId), any());
    }
}
