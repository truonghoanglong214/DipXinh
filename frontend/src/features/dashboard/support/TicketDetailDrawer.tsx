import React, { useCallback, useEffect, useState } from 'react';
import { Send } from 'lucide-react';
import {
  TICKET_CATEGORY_LABELS,
  TICKET_PRIORITY_LABELS,
  TICKET_STATUS_LABELS,
  ticketApi,
  ticketPriorityTone,
  ticketStatusTone,
  type SupportTicketDetailDto,
} from '@/domains/support';
import { Badge, Button, Drawer, LoadingState, Textarea, useToast } from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

export interface TicketDetailDrawerProps {
  shopId: string;
  ticketId: string | null;
  onClose: () => void;
  onUpdated: () => void;
}

export const TicketDetailDrawer: React.FC<TicketDetailDrawerProps> = ({
  shopId,
  ticketId,
  onClose,
  onUpdated,
}) => {
  const { toast } = useToast();
  const [ticket, setTicket] = useState<SupportTicketDetailDto | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [reply, setReply] = useState('');
  const [isSending, setIsSending] = useState(false);

  const loadDetail = useCallback(async () => {
    if (!ticketId) return;
    setIsLoading(true);
    try {
      const data = await ticketApi.getShopTicket(shopId, ticketId);
      setTicket(data);
    } catch (err) {
      toast.error('Không thể tải chi tiết yêu cầu', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [shopId, ticketId, toast]);

  useEffect(() => {
    if (ticketId) {
      loadDetail();
    } else {
      setTicket(null);
      setReply('');
    }
  }, [ticketId, loadDetail]);

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ticketId || !reply.trim()) return;
    setIsSending(true);
    try {
      await ticketApi.addShopMessage(shopId, ticketId, reply.trim());
      setReply('');
      await loadDetail();
      onUpdated();
      toast.success('Đã gửi phản hồi');
    } catch (err) {
      toast.error('Không thể gửi phản hồi', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSending(false);
    }
  };

  return (
    <Drawer
      isOpen={Boolean(ticketId)}
      onClose={onClose}
      title={ticket ? `${ticket.ticketCode} — ${ticket.subject}` : 'Chi tiết yêu cầu hỗ trợ'}
      size="lg"
      mobileSheet
    >
      {isLoading || !ticket ? (
        <LoadingState message="Đang tải hội thoại hỗ trợ..." />
      ) : (
        <div className="space-y-5">
          <div className="flex flex-wrap items-center gap-2">
            <Badge tone={ticketStatusTone(ticket.status)} size="sm" withDot>
              {TICKET_STATUS_LABELS[ticket.status]}
            </Badge>
            <Badge tone={ticketPriorityTone(ticket.priority)} size="sm">
              Ưu tiên: {TICKET_PRIORITY_LABELS[ticket.priority]}
            </Badge>
            <Badge tone="neutral" size="sm">
              {TICKET_CATEGORY_LABELS[ticket.category]}
            </Badge>
          </div>

          <div className="p-4 rounded-xl border border-border-default bg-surface-subtle/50 space-y-2.5">
            <div className="text-[11px] text-ink-muted flex items-center justify-between gap-2">
              <span>Nội dung báo cáo ban đầu</span>
              <span className="font-mono">{formatDateTimeVi(ticket.createdAt)}</span>
            </div>
            <p className="text-sm text-ink whitespace-pre-wrap leading-relaxed">
              {ticket.description}
            </p>
            {ticket.pageUrl && (
              <div className="text-[11px] font-mono text-ink-muted">Trang: {ticket.pageUrl}</div>
            )}
            {ticket.attachments.length > 0 && (
              <div className="flex flex-wrap gap-2 pt-1">
                {ticket.attachments.map((url) => (
                  <a
                    key={url}
                    href={url}
                    target="_blank"
                    rel="noreferrer"
                    className="w-24 h-24 rounded-lg overflow-hidden border border-border-default block hover:opacity-90"
                  >
                    <img src={url} alt="Ảnh lỗi" className="w-full h-full object-cover" />
                  </a>
                ))}
              </div>
            )}
          </div>

          <div className="space-y-3">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Trao đổi ({ticket.messages.length})
            </h3>
            {ticket.messages.length === 0 ? (
              <p className="text-xs text-ink-muted py-4 text-center border border-dashed border-border-default rounded-lg">
                Chưa có phản hồi nào. Đội ngũ DịpXinh sẽ trả lời sớm nhất.
              </p>
            ) : (
              <div className="space-y-2.5">
                {ticket.messages.map((m) => {
                  const isAdmin = m.senderRole === 'PLATFORM_ADMIN';
                  return (
                    <div
                      key={m.id}
                      className={`p-3.5 rounded-xl border text-sm space-y-1 ${
                        isAdmin
                          ? 'bg-primary-soft/45 border-primary-border'
                          : 'bg-surface border-border-default'
                      }`}
                    >
                      <div className="flex items-center justify-between text-[11px] text-ink-muted">
                        <span className="font-semibold text-ink">
                          {isAdmin ? 'Đội ngũ DịpXinh' : 'Cửa hàng của bạn'}
                        </span>
                        <span className="font-mono">{formatDateTimeVi(m.createdAt)}</span>
                      </div>
                      <p className="whitespace-pre-wrap text-ink leading-relaxed">{m.body}</p>
                    </div>
                  );
                })}
              </div>
            )}
          </div>

          {ticket.status !== 'CLOSED' && (
            <form onSubmit={handleSend} className="space-y-2.5 pt-3 border-t border-border-default">
              <Textarea
                value={reply}
                onChange={(e) => setReply(e.target.value)}
                rows={3}
                placeholder="Nhập thêm thông tin hoặc phản hồi cho DịpXinh..."
              />
              <div className="flex justify-end">
                <Button
                  type="submit"
                  variant="primary"
                  size="sm"
                  leftIcon={<Send className="w-3.5 h-3.5" />}
                  isLoading={isSending}
                  disabled={!reply.trim()}
                >
                  Gửi phản hồi
                </Button>
              </div>
            </form>
          )}
        </div>
      )}
    </Drawer>
  );
};
