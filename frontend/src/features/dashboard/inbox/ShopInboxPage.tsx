import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useOutletContext } from 'react-router-dom';
import {
  CheckCircle2,
  Loader2,
  MessageSquare,
  Send,
  Sparkles,
  UserCheck,
} from 'lucide-react';
import {
  CHAT_API_BASE_URL,
  chatApi,
  useChatStream,
  type ChatAiMode,
  type ChatConversationDto,
  type ChatMessageDto,
} from '@/domains/support';
import type { Shop } from '@/domains/tenant';
import { StylistProductCard } from '@/features/storefront/chat/StylistProductCard';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  LoadingState,
  SegmentedControl,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

type InboxFilter = 'ALL' | 'UNREAD' | 'HANDOFF' | 'AI_ACTIVE';

function aiModeBadge(mode: ChatAiMode): { label: string; tone: 'primary' | 'warning' | 'neutral' } {
  switch (mode) {
    case 'AI_ACTIVE':
      return { label: 'AI đang trực', tone: 'primary' };
    case 'HUMAN_HANDOFF':
      return { label: 'Cần người trực', tone: 'warning' };
    case 'AI_DISABLED':
    default:
      return { label: 'Đã tắt AI', tone: 'neutral' };
  }
}

export const ShopInboxPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { toast } = useToast();
  const [filter, setFilter] = useState<InboxFilter>('ALL');
  const [conversations, setConversations] = useState<ChatConversationDto[]>([]);
  const [activeId, setActiveId] = useState<string | null>(null);
  const [messages, setMessages] = useState<ChatMessageDto[]>([]);
  const [isLoadingList, setIsLoadingList] = useState(true);
  const [isLoadingMsgs, setIsLoadingMsgs] = useState(false);
  const [reply, setReply] = useState('');
  const [isSending, setIsSending] = useState(false);
  const [isLoadingCopilot, setIsLoadingCopilot] = useState(false);
  const [copilotSuggestions, setCopilotSuggestions] = useState<string[]>([]);
  const [copilotSummary, setCopilotSummary] = useState<string | null>(null);
  const bottomRef = useRef<HTMLDivElement>(null);

  const activeConv = conversations.find((c) => c.id === activeId) ?? null;

  const loadConversations = useCallback(async () => {
    try {
      const list = await chatApi.listShopConversations(shop.id, filter);
      setConversations(list);
      setActiveId((prev) => prev ?? list[0]?.id ?? null);
    } catch (err) {
      toast.error('Không thể tải hộp thư khách hàng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoadingList(false);
    }
  }, [filter, shop.id, toast]);

  const loadMessages = useCallback(
    async (convId: string) => {
      setIsLoadingMsgs(true);
      try {
        const list = await chatApi.listShopMessages(shop.id, convId);
        setMessages(list);
        setConversations((prev) =>
          prev.map((c) => (c.id === convId ? { ...c, unreadForShop: 0 } : c))
        );
      } catch (err) {
        toast.error('Không thể tải tin nhắn', {
          description: err instanceof Error ? err.message : undefined,
        });
      } finally {
        setIsLoadingMsgs(false);
      }
    },
    [shop.id, toast]
  );

  useEffect(() => {
    setIsLoadingList(true);
    void loadConversations();
  }, [loadConversations]);

  useEffect(() => {
    setCopilotSuggestions([]);
    setCopilotSummary(null);
    if (activeId) {
      void loadMessages(activeId);
    } else {
      setMessages([]);
    }
  }, [activeId, loadMessages]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages]);

  useChatStream({
    url: `${CHAT_API_BASE_URL}/v1/shops/${encodeURIComponent(shop.id)}/chat/stream`,
    useAuthHeader: true,
    onEvent: (eventName, payload) => {
      if (eventName === 'message.created') {
        const msg = payload as ChatMessageDto;
        if (msg.conversationId === activeId) {
          setMessages((prev) => (prev.some((m) => m.id === msg.id) ? prev : [...prev, msg]));
        }
      } else if (eventName === 'conversation.updated') {
        const updated = payload as ChatConversationDto;
        setConversations((prev) => {
          const exists = prev.some((c) => c.id === updated.id);
          const next = exists
            ? prev.map((c) => (c.id === updated.id ? updated : c))
            : [updated, ...prev];
          return [...next].sort(
            (a, b) => new Date(b.lastMessageAt).getTime() - new Date(a.lastMessageAt).getTime()
          );
        });
      }
    },
    onPollFallback: () => {
      void loadConversations();
    },
  });

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeId || !reply.trim()) return;
    setIsSending(true);
    try {
      const sent = await chatApi.sendShopReply(shop.id, activeId, { body: reply.trim() });
      setReply('');
      setMessages((prev) => (prev.some((m) => m.id === sent.id) ? prev : [...prev, sent]));
      setConversations((prev) =>
        prev.map((c) =>
          c.id === activeId ? { ...c, aiMode: 'HUMAN_HANDOFF', unreadForShop: 0 } : c
        )
      );
    } catch (err) {
      toast.error('Không thể gửi tin nhắn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSending(false);
    }
  };

  const handleToggleAiMode = async () => {
    if (!activeConv) return;
    const nextMode: ChatAiMode = activeConv.aiMode === 'AI_ACTIVE' ? 'HUMAN_HANDOFF' : 'AI_ACTIVE';
    try {
      const updated = await chatApi.updateAiMode(shop.id, activeConv.id, nextMode);
      setConversations((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
      toast.success(
        nextMode === 'AI_ACTIVE' ? 'Đã bật lại AI Stylist tự động' : 'Đã tạm dừng AI cho hội thoại này'
      );
    } catch (err) {
      toast.error('Không thể đổi chế độ AI', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const handleResolve = async () => {
    if (!activeConv) return;
    const nextStatus = activeConv.status === 'RESOLVED' ? 'OPEN' : 'RESOLVED';
    try {
      const updated = await chatApi.updateConversationStatus(shop.id, activeConv.id, nextStatus);
      setConversations((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
      toast.success(nextStatus === 'RESOLVED' ? 'Đã đánh dấu hoàn tất' : 'Đã mở lại hội thoại');
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái', {
        description: err instanceof Error ? err.message : undefined,
      });
    }
  };

  const handleCopilot = async () => {
    if (!activeConv) return;
    setIsLoadingCopilot(true);
    try {
      const result = await chatApi.generateCopilotDraft(shop.id, activeConv.id);
      setCopilotSummary(result.conversationSummary || null);
      setCopilotSuggestions(result.suggestedReplies || []);
    } catch (err) {
      toast.error('Không thể lấy gợi ý AI Copilot', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoadingCopilot(false);
    }
  };

  return (
    <div className="space-y-4">
      <PageHeader
        title="Hộp thư Khách hàng (Storefront Chat)"
        subtitle="Theo dõi tin nhắn realtime từ khách trên Storefront, bật/tắt AI Stylist và dùng gợi ý AI Copilot."
      />

      <SegmentedControl
        value={filter}
        onChange={(v) => setFilter(v as InboxFilter)}
        options={[
          { value: 'ALL', label: 'Tất cả' },
          { value: 'UNREAD', label: 'Chưa đọc' },
          { value: 'HANDOFF', label: 'Cần người trực' },
          { value: 'AI_ACTIVE', label: 'AI đang trực' },
        ]}
      />

      <Card className="border-border-default bg-surface overflow-hidden">
        <div className="grid grid-cols-1 lg:grid-cols-12 min-h-[560px] max-h-[72vh]">
          {/* Conversation list */}
          <aside className="lg:col-span-4 border-b lg:border-b-0 lg:border-r border-border-default flex flex-col overflow-hidden">
            <div className="flex-1 overflow-y-auto divide-y divide-border-subtle">
              {isLoadingList ? (
                <div className="p-6">
                  <LoadingState message="Đang tải hội thoại..." />
                </div>
              ) : conversations.length === 0 ? (
                <div className="p-6">
                  <EmptyState
                    icon={<MessageSquare className="w-7 h-7" />}
                    title="Chưa có cuộc trò chuyện"
                    description="Khi khách nhắn trên Storefront, hội thoại sẽ xuất hiện realtime tại đây."
                  />
                </div>
              ) : (
                conversations.map((c) => {
                  const badge = aiModeBadge(c.aiMode);
                  const selected = c.id === activeId;
                  return (
                    <button
                      key={c.id}
                      type="button"
                      onClick={() => setActiveId(c.id)}
                      className={`w-full text-left p-3.5 transition-colors cursor-pointer space-y-1.5 ${
                        selected ? 'bg-primary-soft/45' : 'hover:bg-surface-subtle/60'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-semibold text-ink truncate">
                          {c.guestName || 'Khách vãng lai'}
                          {c.guestPhone ? ` · ${c.guestPhone}` : ''}
                        </span>
                        {c.unreadForShop > 0 && (
                          <span className="px-1.5 py-0.5 rounded-full bg-primary text-primary-foreground text-[10px] font-mono tabular-nums shrink-0">
                            {c.unreadForShop}
                          </span>
                        )}
                      </div>
                      <p className="text-xs text-ink-muted truncate">
                        {c.lastMessagePreview || 'Hội thoại mới'}
                      </p>
                      <div className="flex items-center justify-between gap-2">
                        <Badge tone={badge.tone} size="sm">
                          {badge.label}
                        </Badge>
                        <span className="text-[10px] font-mono text-ink-muted tabular-nums">
                          {formatDateTimeVi(c.lastMessageAt)}
                        </span>
                      </div>
                    </button>
                  );
                })
              )}
            </div>
          </aside>

          {/* Active thread */}
          <section className="lg:col-span-8 flex flex-col overflow-hidden bg-canvas/35">
            {!activeConv ? (
              <div className="flex-1 flex items-center justify-center p-8 text-xs text-ink-muted">
                Chọn một cuộc trò chuyện bên trái để bắt đầu hỗ trợ khách hàng.
              </div>
            ) : (
              <>
                {/* Thread header */}
                <div className="px-4 py-3 bg-surface border-b border-border-default flex flex-wrap items-center justify-between gap-2 shrink-0">
                  <div className="min-w-0">
                    <div className="flex items-center gap-2">
                      <span className="text-sm font-semibold text-ink truncate">
                        {activeConv.guestName || 'Khách vãng lai'}
                      </span>
                      <Badge tone={aiModeBadge(activeConv.aiMode).tone} size="sm">
                        {aiModeBadge(activeConv.aiMode).label}
                      </Badge>
                    </div>
                    {activeConv.guestPhone && (
                      <p className="text-[11px] font-mono text-ink-muted">{activeConv.guestPhone}</p>
                    )}
                  </div>
                  <div className="flex items-center gap-2">
                    <Button variant="outline" size="sm" onClick={handleToggleAiMode}>
                      {activeConv.aiMode === 'AI_ACTIVE' ? 'Tắt AI' : 'Bật lại AI'}
                    </Button>
                    <Button
                      variant={activeConv.status === 'RESOLVED' ? 'secondary' : 'outline'}
                      size="sm"
                      leftIcon={<CheckCircle2 className="w-3.5 h-3.5" />}
                      onClick={handleResolve}
                    >
                      {activeConv.status === 'RESOLVED' ? 'Mở lại' : 'Đã xong'}
                    </Button>
                  </div>
                </div>

                {/* AI Context Strip */}
                {(copilotSummary || activeConv.aiSummary) && (
                  <div className="px-4 py-2 bg-primary-soft/35 border-b border-primary-border text-xs text-ink flex items-center gap-2 shrink-0">
                    <Sparkles className="w-3.5 h-3.5 text-primary shrink-0" />
                    <span className="truncate">
                      <strong>Tóm tắt AI:</strong> {copilotSummary || activeConv.aiSummary}
                    </span>
                  </div>
                )}

                {/* Messages */}
                <div className="flex-1 overflow-y-auto p-4 space-y-3">
                  {isLoadingMsgs ? (
                    <LoadingState message="Đang tải tin nhắn..." />
                  ) : (
                    messages.map((m) => {
                      const isShopOrAi =
                        m.senderType === 'SHOP_STAFF' || m.senderType === 'AI_STYLIST';
                      if (m.senderType === 'SYSTEM') {
                        return (
                          <div key={m.id} className="text-center">
                            <Badge tone="neutral" size="sm">
                              {m.body}
                            </Badge>
                          </div>
                        );
                      }
                      return (
                        <div
                          key={m.id}
                          className={`flex flex-col ${isShopOrAi ? 'items-end' : 'items-start'} space-y-1.5`}
                        >
                          <div
                            className={`max-w-[78%] rounded-2xl px-3.5 py-2.5 text-xs leading-relaxed whitespace-pre-wrap ${
                              m.senderType === 'SHOP_STAFF'
                                ? 'bg-primary text-primary-foreground rounded-br-sm'
                                : m.senderType === 'AI_STYLIST'
                                  ? 'bg-primary-soft border border-primary-border text-ink rounded-br-sm'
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
                              <span className="inline-flex items-center gap-1 text-[10px] opacity-90 mb-1">
                                <UserCheck className="w-3 h-3" />
                                Nhân viên shop
                              </span>
                            )}
                            {m.attachments.length > 0 && (
                              <div className="flex flex-wrap gap-1.5 mb-1.5">
                                {m.attachments.map((url) => (
                                  <a key={url} href={url} target="_blank" rel="noreferrer">
                                    <img
                                      src={url}
                                      alt="Ảnh khách gửi"
                                      className="w-28 h-28 object-cover rounded-lg border border-border-default"
                                    />
                                  </a>
                                ))}
                              </div>
                            )}
                            {m.body && <div>{m.body}</div>}
                          </div>
                          {m.structuredCards.length > 0 && (
                            <div className="w-full max-w-[300px] space-y-1.5">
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

                {/* AI Copilot bar + Composer */}
                <div className="p-3 bg-surface border-t border-border-default space-y-2 shrink-0">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      leftIcon={<Sparkles className="w-3.5 h-3.5" />}
                      isLoading={isLoadingCopilot}
                      onClick={handleCopilot}
                    >
                      Gợi ý câu trả lời AI
                    </Button>
                    {copilotSuggestions.map((s, idx) => (
                      <button
                        key={idx}
                        type="button"
                        onClick={() => setReply(s)}
                        className="px-2.5 py-1 rounded-full border border-primary-border bg-primary-soft/50 text-[11px] text-primary hover:bg-primary-soft transition-colors cursor-pointer truncate max-w-[260px]"
                        title={s}
                      >
                        {s}
                      </button>
                    ))}
                  </div>
                  <form onSubmit={handleSend} className="flex items-center gap-2">
                    <input
                      value={reply}
                      onChange={(e) => setReply(e.target.value)}
                      disabled={isSending}
                      placeholder="Nhập trả lời (AI sẽ tự nhường quyền khi bạn gửi)..."
                      className="flex-1 min-w-0 h-9 px-3 rounded-lg border border-border-default bg-canvas text-xs text-ink focus:outline-none focus:border-primary"
                    />
                    <Button
                      type="submit"
                      variant="primary"
                      size="sm"
                      leftIcon={
                        isSending ? (
                          <Loader2 className="w-3.5 h-3.5 animate-spin" />
                        ) : (
                          <Send className="w-3.5 h-3.5" />
                        )
                      }
                      disabled={isSending || !reply.trim()}
                    >
                      Gửi
                    </Button>
                  </form>
                </div>
              </>
            )}
          </section>
        </div>
      </Card>
    </div>
  );
};
