import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  ImagePlus,
  Loader2,
  MessageCircle,
  Send,
  Sparkles,
  UserCheck,
  X,
} from 'lucide-react';
import { useAuth } from '@/domains/auth';
import {
  CHAT_API_BASE_URL,
  chatApi,
  useChatStream,
  type ChatConversationDto,
  type ChatMessageDto,
} from '@/domains/support';
import type { Shop } from '@/domains/tenant';
import { Badge, Button, Input } from '@/shared/ui';
import { StylistProductCard } from './StylistProductCard';

interface StoredChatSession {
  conversationId: string;
  visitorToken: string | null;
}

const QUICK_PROMPTS = [
  'Tư vấn đồ đi tiệc theo dáng & ngân sách',
  'Kiểm tra lịch trống cuối tuần này',
  'Giờ mở cửa & chính sách đặt cọc',
  'Tra cứu đơn hàng của tôi',
];

function storageKey(slug: string): string {
  return `dx_chat_v1_${slug}`;
}

function readStoredSession(slug: string): StoredChatSession | null {
  try {
    const raw = localStorage.getItem(storageKey(slug));
    if (!raw) return null;
    const parsed = JSON.parse(raw) as StoredChatSession;
    return parsed?.conversationId ? parsed : null;
  } catch {
    return null;
  }
}

export interface StorefrontChatWidgetProps {
  shop: Shop;
}

export const StorefrontChatWidget: React.FC<StorefrontChatWidgetProps> = ({ shop }) => {
  const { isAuthenticated } = useAuth();
  const [isOpen, setIsOpen] = useState(false);
  const [conversation, setConversation] = useState<ChatConversationDto | null>(null);
  const [visitorToken, setVisitorToken] = useState<string | null>(null);
  const [messages, setMessages] = useState<ChatMessageDto[]>([]);
  const [isBootstrapping, setIsBootstrapping] = useState(false);
  const [isSending, setIsSending] = useState(false);
  const [input, setInput] = useState('');
  const [pendingImageUrl, setPendingImageUrl] = useState<string | null>(null);
  const [isUploading, setIsUploading] = useState(false);
  const [showContactBar, setShowContactBar] = useState(false);
  const [guestName, setGuestName] = useState('');
  const [guestPhone, setGuestPhone] = useState('');
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);

  const ensureConversation = useCallback(async () => {
    if (conversation) return { id: conversation.id, token: visitorToken };
    setIsBootstrapping(true);
    setErrorMsg(null);
    try {
      const stored = readStoredSession(shop.slug);
      if (stored && !isAuthenticated) {
        try {
          const existingMsgs = await chatApi.listStorefrontMessages(
            shop.slug,
            stored.conversationId,
            stored.visitorToken
          );
          setVisitorToken(stored.visitorToken);
          setMessages(existingMsgs);
          setConversation({
            id: stored.conversationId,
            shopId: shop.id,
            customerUserId: null,
            customerProfileId: null,
            guestName: null,
            guestPhone: null,
            status: 'OPEN',
            aiMode: 'AI_ACTIVE',
            aiSummary: null,
            aiTurnsUsed: 0,
            lastMessagePreview: null,
            lastMessageAt: new Date().toISOString(),
            unreadForShop: 0,
            unreadForCustomer: 0,
            createdAt: new Date().toISOString(),
            updatedAt: new Date().toISOString(),
          });
          return { id: stored.conversationId, token: stored.visitorToken };
        } catch {
          localStorage.removeItem(storageKey(shop.slug));
        }
      }

      const started = await chatApi.startOrResumeConversation(shop.slug);
      setConversation(started.conversation);
      setVisitorToken(started.visitorToken);
      if (started.visitorToken) {
        localStorage.setItem(
          storageKey(shop.slug),
          JSON.stringify({
            conversationId: started.conversation.id,
            visitorToken: started.visitorToken,
          } satisfies StoredChatSession)
        );
      }
      const initialMsgs = await chatApi.listStorefrontMessages(
        shop.slug,
        started.conversation.id,
        started.visitorToken
      );
      setMessages(initialMsgs);
      return { id: started.conversation.id, token: started.visitorToken };
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể mở khung chat lúc này.');
      return null;
    } finally {
      setIsBootstrapping(false);
    }
  }, [conversation, isAuthenticated, shop.id, shop.slug, visitorToken]);

  useEffect(() => {
    if (isOpen && !conversation) {
      void ensureConversation();
    }
  }, [isOpen, conversation, ensureConversation]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, isOpen]);

  const refreshMessages = useCallback(async () => {
    if (!conversation) return;
    try {
      const list = await chatApi.listStorefrontMessages(shop.slug, conversation.id, visitorToken);
      setMessages(list);
    } catch {
      // silent polling failure
    }
  }, [conversation, shop.slug, visitorToken]);

  const streamUrl =
    isOpen && conversation
      ? `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(shop.slug)}/chat/conversations/${encodeURIComponent(conversation.id)}/stream${
          !isAuthenticated && visitorToken
            ? `?visitorToken=${encodeURIComponent(visitorToken)}`
            : ''
        }`
      : null;

  useChatStream({
    url: streamUrl,
    useAuthHeader: isAuthenticated,
    onEvent: (name, payload) => {
      if (name === 'message.created') {
        const msg = payload as ChatMessageDto;
        setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
      } else if (name === 'conversation.updated') {
        setConversation(payload as ChatConversationDto);
      }
    },
    onPollFallback: refreshMessages,
  });

  const handleUploadImage = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setIsUploading(true);
    setErrorMsg(null);
    try {
      const uploaded = await chatApi.uploadStorefrontImage(shop.slug, file);
      setPendingImageUrl(uploaded.url);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể tải ảnh.');
    } finally {
      setIsUploading(false);
    }
  };

  const sendMessageText = async (rawText: string) => {
    const text = rawText.trim();
    if (!text && !pendingImageUrl) return;
    setIsSending(true);
    setErrorMsg(null);
    try {
      const active = await ensureConversation();
      if (!active) return;
      const attachments = pendingImageUrl ? [pendingImageUrl] : [];
      setInput('');
      setPendingImageUrl(null);
      const sent = await chatApi.sendStorefrontMessage(
        shop.slug,
        active.id,
        { body: text, attachments },
        active.token
      );
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      await refreshMessages();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Gửi tin nhắn thất bại.');
    } finally {
      setIsSending(false);
    }
  };

  const handleSaveContact = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!conversation || !guestName.trim() || !guestPhone.trim()) return;
    setErrorMsg(null);
    try {
      const updated = await chatApi.updateGuestContact(
        shop.slug,
        conversation.id,
        { guestName: guestName.trim(), guestPhone: guestPhone.trim() },
        visitorToken
      );
      setConversation(updated);
      setShowContactBar(false);
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể lưu thông tin liên hệ.');
    }
  };

  const handleRequestHandoff = async () => {
    if (!conversation) return;
    try {
      const updated = await chatApi.requestHandoff(shop.slug, conversation.id, visitorToken);
      setConversation(updated);
      await refreshMessages();
    } catch (err) {
      setErrorMsg(err instanceof Error ? err.message : 'Không thể chuyển nhân viên shop.');
    }
  };

  const isHumanMode = conversation?.aiMode === 'HUMAN_HANDOFF';

  return (
    <div className="fixed right-4 bottom-20 sm:bottom-5 z-40">
      {!isOpen ? (
        <button
          type="button"
          onClick={() => setIsOpen(true)}
          aria-label="Mở tư vấn AI Stylist & Chat với cửa hàng"
          className="inline-flex items-center gap-2 px-4 py-3 rounded-full bg-primary text-primary-foreground shadow-lg hover:opacity-95 transition-transform active:scale-95 cursor-pointer"
        >
          <Sparkles className="w-4 h-4" />
          <span className="text-xs font-semibold hidden sm:inline">Tư vấn & AI Stylist</span>
          <MessageCircle className="w-4 h-4 sm:hidden" />
        </button>
      ) : (
        <div
          role="dialog"
          aria-label={`Trò chuyện với ${shop.name}`}
          className="w-[calc(100vw-2rem)] sm:w-[390px] h-[540px] max-h-[78vh] rounded-2xl border border-border-default bg-surface shadow-2xl flex flex-col overflow-hidden"
        >
          {/* Header */}
          <div className="px-4 py-3 bg-primary text-primary-foreground flex items-center justify-between gap-2 shrink-0">
            <div className="min-w-0">
              <div className="flex items-center gap-1.5">
                <span className="text-sm font-semibold truncate">{shop.name}</span>
              </div>
              <div className="flex items-center gap-1.5 text-[11px] opacity-90 mt-0.5">
                {isHumanMode ? (
                  <>
                    <UserCheck className="w-3 h-3" />
                    <span>Nhân viên shop trực tiếp hỗ trợ</span>
                  </>
                ) : (
                  <>
                    <Sparkles className="w-3 h-3" />
                    <span>AI Stylist đang hỗ trợ</span>
                  </>
                )}
              </div>
            </div>
            <button
              type="button"
              onClick={() => setIsOpen(false)}
              aria-label="Đóng khung chat"
              className="p-1.5 rounded-lg hover:bg-white/15 transition-colors cursor-pointer"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          {/* Sub-bar: Contact & Handoff */}
          <div className="px-3 py-2 border-b border-border-subtle bg-surface-subtle/60 flex items-center justify-between gap-2 text-[11px] shrink-0">
            <button
              type="button"
              onClick={() => setShowContactBar((v) => !v)}
              className="text-primary font-medium hover:underline cursor-pointer truncate"
            >
              {conversation?.guestPhone
                ? `${conversation.guestName || 'Khách'} · ${conversation.guestPhone}`
                : 'Để lại Tên & SĐT'}
            </button>
            {!isHumanMode && conversation && (
              <button
                type="button"
                onClick={handleRequestHandoff}
                className="text-ink-muted hover:text-ink font-medium shrink-0 cursor-pointer"
              >
                Gặp nhân viên shop
              </button>
            )}
          </div>

          {showContactBar && (
            <form
              onSubmit={handleSaveContact}
              className="p-2.5 border-b border-border-default bg-surface space-y-2 shrink-0"
            >
              <div className="grid grid-cols-2 gap-2">
                <Input
                  value={guestName}
                  onChange={(e) => setGuestName(e.target.value)}
                  placeholder="Họ và tên"
                  className="h-8 text-xs"
                />
                <Input
                  value={guestPhone}
                  onChange={(e) => setGuestPhone(e.target.value)}
                  placeholder="Số điện thoại"
                  className="h-8 text-xs"
                />
              </div>
              <div className="flex justify-end gap-1.5">
                <Button variant="ghost" size="sm" onClick={() => setShowContactBar(false)}>
                  Đóng
                </Button>
                <Button type="submit" variant="primary" size="sm">
                  Lưu liên hệ
                </Button>
              </div>
            </form>
          )}

          {/* Message Timeline */}
          <div className="flex-1 overflow-y-auto p-3 space-y-3 bg-canvas/50">
            {isBootstrapping ? (
              <div className="h-full flex items-center justify-center text-xs text-ink-muted gap-2">
                <Loader2 className="w-4 h-4 animate-spin text-primary" />
                <span>Đang kết nối cửa hàng...</span>
              </div>
            ) : messages.length === 0 ? (
              <div className="space-y-3 py-4">
                <div className="p-3 rounded-xl bg-surface border border-border-default text-xs text-ink leading-relaxed">
                  Chào bạn! Mình là <strong>AI Stylist của {shop.name}</strong>. Bạn cứ mô tả dịp mặc, ngân sách, ngày thuê hoặc gửi ảnh phong cách — mình sẽ tìm mẫu <strong>còn trống lịch thật</strong> giúp bạn nhé!
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {QUICK_PROMPTS.map((prompt) => (
                    <button
                      key={prompt}
                      type="button"
                      onClick={() => void sendMessageText(prompt)}
                      className="px-2.5 py-1.5 rounded-full border border-primary-border bg-primary-soft/50 text-[11px] font-medium text-primary hover:bg-primary-soft transition-colors cursor-pointer text-left"
                    >
                      {prompt}
                    </button>
                  ))}
                </div>
              </div>
            ) : (
              messages.map((m) => {
                if (m.senderType === 'SYSTEM') {
                  return (
                    <div key={m.id} className="text-center">
                      <Badge tone="neutral" size="sm">
                        {m.body}
                      </Badge>
                    </div>
                  );
                }
                const isCustomer = m.senderType === 'CUSTOMER';
                return (
                  <div
                    key={m.id}
                    className={`flex flex-col ${isCustomer ? 'items-end' : 'items-start'} space-y-1.5`}
                  >
                    <div
                      className={`max-w-[85%] rounded-2xl px-3.5 py-2.5 text-xs leading-relaxed whitespace-pre-wrap ${
                        isCustomer
                          ? 'bg-primary text-primary-foreground rounded-br-sm'
                          : 'bg-surface border border-border-default text-ink rounded-bl-sm'
                      }`}
                    >
                      {m.senderType === 'AI_STYLIST' && (
                        <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-primary mb-1">
                          <Sparkles className="w-3 h-3" />
                          AI Stylist
                        </span>
                      )}
                      {m.senderType === 'SHOP_STAFF' && (
                        <span className="inline-flex items-center gap-1 text-[10px] font-semibold text-status-success-text mb-1">
                          <UserCheck className="w-3 h-3" />
                          Nhân viên shop
                        </span>
                      )}
                      {m.attachments.length > 0 && (
                        <div className="flex flex-wrap gap-1.5 mb-1.5">
                          {m.attachments.map((url) => (
                            <img
                              key={url}
                              src={url}
                              alt="Ảnh đính kèm"
                              className="w-28 h-28 object-cover rounded-lg border border-border-default"
                            />
                          ))}
                        </div>
                      )}
                      {m.body && <div>{m.body}</div>}
                    </div>
                    {m.structuredCards.length > 0 && (
                      <div className="w-full max-w-[90%] space-y-2">
                        {m.structuredCards.map((card, i) => (
                          <StylistProductCard
                            key={`${card.productId}-${i}`}
                            shopSlug={shop.slug}
                            card={card}
                          />
                        ))}
                      </div>
                    )}
                  </div>
                );
              })
            )}
            <div ref={bottomRef} />
          </div>

          {errorMsg && (
            <div className="px-3 py-1.5 bg-status-danger-soft text-status-danger-text text-[11px] border-t border-status-danger-border shrink-0">
              {errorMsg}
            </div>
          )}

          {/* Composer */}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              void sendMessageText(input);
            }}
            className="p-2.5 border-t border-border-default bg-surface space-y-2 shrink-0"
          >
            {pendingImageUrl && (
              <div className="relative inline-block">
                <img
                  src={pendingImageUrl}
                  alt="Ảnh phong cách"
                  className="w-14 h-14 rounded-lg object-cover border border-border-default"
                />
                <button
                  type="button"
                  aria-label="Xóa ảnh"
                  onClick={() => setPendingImageUrl(null)}
                  className="absolute -top-1.5 -right-1.5 p-0.5 rounded-full bg-ink text-white cursor-pointer"
                >
                  <X className="w-3 h-3" />
                </button>
              </div>
            )}
            <div className="flex items-center gap-1.5">
              <label
                title="Gửi ảnh phong cách tham khảo"
                className="p-2 rounded-lg text-ink-muted hover:text-primary hover:bg-surface-subtle transition-colors cursor-pointer shrink-0"
              >
                {isUploading ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <ImagePlus className="w-4 h-4" />
                )}
                <input
                  type="file"
                  accept="image/jpeg,image/png,image/webp"
                  onChange={handleUploadImage}
                  disabled={isUploading || isSending}
                  className="sr-only"
                />
              </label>
              <input
                value={input}
                onChange={(e) => setInput(e.target.value)}
                disabled={isSending}
                placeholder="Nhắn nhu cầu, ngày thuê, ngân sách..."
                className="flex-1 min-w-0 h-9 px-3 rounded-lg border border-border-default bg-canvas text-xs text-ink focus:outline-none focus:border-primary"
              />
              <button
                type="submit"
                disabled={isSending || (!input.trim() && !pendingImageUrl)}
                aria-label="Gửi tin nhắn"
                className="h-9 w-9 rounded-lg bg-primary text-primary-foreground flex items-center justify-center disabled:opacity-50 cursor-pointer shrink-0"
              >
                {isSending ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Send className="w-4 h-4" />
                )}
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
};
