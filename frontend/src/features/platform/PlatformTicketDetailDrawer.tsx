import React, { useCallback, useEffect, useState } from 'react';
import { Lock, RefreshCw, Send, Sparkles } from 'lucide-react';
import {
  TICKET_CATEGORY_LABELS,
  TICKET_PRIORITY_LABELS,
  TICKET_STATUS_LABELS,
  ticketApi,
  ticketPriorityTone,
  ticketStatusTone,
  type SupportTicketDetailDto,
  type TicketPriority,
  type TicketStatus,
} from '@/domains/support';
import { Badge, Button, Drawer, LoadingState, Select, Switch, Textarea, useToast } from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

export interface PlatformTicketDetailDrawerProps {
  ticketId: string | null;
  onClose: () => void;
  onUpdated: () => void;
}

export const PlatformTicketDetailDrawer: React.FC<PlatformTicketDetailDrawerProps> = ({
  ticketId,
  onClose,
  onUpdated,
}) => {
  const { toast } = useToast();
  const [ticket, setTicket] = useState<SupportTicketDetailDto | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [reply, setReply] = useState('');
  const [isInternalNote, setIsInternalNote] = useState(false);
  const [isSending, setIsSending] = useState(false);
  const [isUpdatingMeta, setIsUpdatingMeta] = useState(false);
  const [isRetriaging, setIsRetriaging] = useState(false);

  const loadDetail = useCallback(async () => {
    if (!ticketId) return;
    setIsLoading(true);
    try {
      const data = await ticketApi.getPlatformTicket(ticketId);
      setTicket(data);
    } catch (err) {
      toast.error('Không thể tải chi tiết ticket', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [ticketId, toast]);

  useEffect(() => {
    if (ticketId) {
      loadDetail();
    } else {
      setTicket(null);
      setReply('');
      setIsInternalNote(false);
    }
  }, [ticketId, loadDetail]);

  const handleStatusChange = async (nextStatus?: TicketStatus, nextPriority?: TicketPriority) => {
    if (!ticketId) return;
    setIsUpdatingMeta(true);
    try {
      await ticketApi.updatePlatformStatus(ticketId, {
        status: nextStatus,
        priority: nextPriority,
      });
      await loadDetail();
      onUpdated();
      toast.success('Đã cập nhật trạng thái ticket');
    } catch (err) {
      toast.error('Không thể cập nhật trạng thái', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsUpdatingMeta(false);
    }
  };

  const handleRetriage = async () => {
    if (!ticketId) return;
    setIsRetriaging(true);
    try {
      await ticketApi.retriagePlatformTicket(ticketId);
      await loadDetail();
      onUpdated();
      toast.success('Đã đưa ticket vào hàng đợi phân tích AI lại');
    } catch (err) {
      toast.error('Không thể yêu cầu phân tích lại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsRetriaging(false);
    }
  };

  const handleSend = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!ticketId || !reply.trim()) return;
    setIsSending(true);
    try {
      await ticketApi.addPlatformMessage(ticketId, {
        body: reply.trim(),
        isInternalNote,
      });
      setReply('');
      await loadDetail();
      onUpdated();
      toast.success(isInternalNote ? 'Đã lưu ghi chú nội bộ' : 'Đã gửi phản hồi tới cửa hàng');
    } catch (err) {
      toast.error('Không thể gửi tin nhắn', {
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
      title={ticket ? `${ticket.ticketCode} — ${ticket.shopName || 'Shop'}` : 'Xử lý Support Ticket'}
      description={ticket?.subject}
      size="xl"
    >
      {isLoading || !ticket ? (
        <LoadingState message="Đang tải ticket & phân tích AI..." />
      ) : (
        <div className="space-y-5">
          {/* Status & Priority controls */}
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 p-3.5 rounded-xl border border-border-default bg-surface-subtle/50">
            <div className="space-y-1">
              <span className="text-[11px] font-semibold text-ink-muted uppercase">Trạng thái</span>
              <Select
                value={ticket.status}
                disabled={isUpdatingMeta}
                onChange={(e) => handleStatusChange(e.target.value as TicketStatus, undefined)}
                options={(Object.keys(TICKET_STATUS_LABELS) as TicketStatus[]).map((k) => ({
                  value: k,
                  label: TICKET_STATUS_LABELS[k],
                }))}
              />
            </div>
            <div className="space-y-1">
              <span className="text-[11px] font-semibold text-ink-muted uppercase">Mức ưu tiên</span>
              <Select
                value={ticket.priority}
                disabled={isUpdatingMeta}
                onChange={(e) => handleStatusChange(undefined, e.target.value as TicketPriority)}
                options={(Object.keys(TICKET_PRIORITY_LABELS) as TicketPriority[]).map((k) => ({
                  value: k,
                  label: TICKET_PRIORITY_LABELS[k],
                }))}
              />
            </div>
          </div>

          {/* AI Auto-Triage Card */}
          <div className="p-4 rounded-xl border border-primary-border bg-primary-soft/35 space-y-2.5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 text-xs font-semibold text-primary">
                <Sparkles className="w-4 h-4" />
                <span>AI Auto-Triage</span>
                <Badge tone="neutral" size="sm">
                  {ticket.aiTriageStatus}
                </Badge>
              </div>
              <Button
                variant="outline"
                size="sm"
                leftIcon={<RefreshCw className="w-3 h-3" />}
                isLoading={isRetriaging}
                onClick={handleRetriage}
              >
                Phân tích lại
              </Button>
            </div>

            {ticket.aiTriageResult ? (
              <div className="space-y-2 text-xs text-ink">
                <div className="flex flex-wrap items-center gap-2">
                  <Badge tone={ticketPriorityTone(ticket.aiTriageResult.suggestedPriority)} size="sm">
                    Đề xuất ưu tiên: {TICKET_PRIORITY_LABELS[ticket.aiTriageResult.suggestedPriority]}
                  </Badge>
                  <Badge tone="info" size="sm">
                    {TICKET_CATEGORY_LABELS[ticket.aiTriageResult.suggestedCategory]}
                  </Badge>
                  <span className="font-mono text-ink-muted">
                    Độ tin cậy: {Math.round((ticket.aiTriageResult.confidence || 0) * 100)}%
                  </span>
                </div>
                <p>
                  <strong className="text-ink">Tóm tắt:</strong> {ticket.aiTriageResult.summary}
                </p>
                <p>
                  <strong className="text-ink">Nguyên nhân nghi ngờ:</strong>{' '}
                  {ticket.aiTriageResult.suspectedRootCause}
                </p>
                {ticket.aiTriageResult.draftReply && (
                  <div className="pt-1 flex items-center justify-between gap-2">
                    <span className="text-ink-muted italic truncate">
                      Nháp: “{ticket.aiTriageResult.draftReply}”
                    </span>
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        setIsInternalNote(false);
                        setReply(ticket.aiTriageResult!.draftReply);
                      }}
                    >
                      Dùng nháp phản hồi AI
                    </Button>
                  </div>
                )}
              </div>
            ) : (
              <p className="text-xs text-ink-muted">
                {ticket.aiTriageStatus === 'PENDING' || ticket.aiTriageStatus === 'PROCESSING'
                  ? 'Hệ thống AI đang xếp hàng phân tích ticket...'
                  : 'Chưa có kết quả phân tích AI (AI đang tắt hoặc chưa hoàn tất).'}
              </p>
            )}
          </div>

          {/* Original Report */}
          <div className="p-4 rounded-xl border border-border-default bg-surface space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2 text-[11px] text-ink-muted">
              <div className="flex items-center gap-2">
                <Badge tone={ticketStatusTone(ticket.status)} size="sm" withDot>
                  {TICKET_STATUS_LABELS[ticket.status]}
                </Badge>
                <span>{TICKET_CATEGORY_LABELS[ticket.category]}</span>
              </div>
              <span className="font-mono">{formatDateTimeVi(ticket.createdAt)}</span>
            </div>
            <p className="text-sm text-ink whitespace-pre-wrap leading-relaxed">
              {ticket.description}
            </p>
            {ticket.pageUrl && (
              <p className="text-[11px] font-mono text-ink-muted">Trang: {ticket.pageUrl}</p>
            )}
            {ticket.attachments.length > 0 && (
              <div className="flex flex-wrap gap-2 pt-1">
                {ticket.attachments.map((url) => (
                  <a
                    key={url}
                    href={url}
                    target="_blank"
                    rel="noreferrer"
                    className="w-24 h-24 rounded-lg border border-border-default overflow-hidden block hover:opacity-90"
                  >
                    <img src={url} alt="Ảnh đính kèm" className="w-full h-full object-cover" />
                  </a>
                ))}
              </div>
            )}
          </div>

          {/* Thread */}
          <div className="space-y-2.5">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-ink-muted">
              Nhật ký trao đổi ({ticket.messages.length})
            </h3>
            {ticket.messages.map((m) => (
              <div
                key={m.id}
                className={`p-3.5 rounded-xl border text-sm space-y-1 ${
                  m.isInternalNote
                    ? 'bg-status-warning-soft/50 border-status-warning-border'
                    : m.senderRole === 'PLATFORM_ADMIN'
                      ? 'bg-primary-soft/40 border-primary-border'
                      : 'bg-surface border-border-default'
                }`}
              >
                <div className="flex items-center justify-between text-[11px] text-ink-muted">
                  <span className="font-semibold text-ink flex items-center gap-1.5">
                    {m.isInternalNote && <Lock className="w-3 h-3 text-status-warning-text" />}
                    {m.isInternalNote
                      ? 'Ghi chú nội bộ (chỉ Admin thấy)'
                      : m.senderRole === 'PLATFORM_ADMIN'
                        ? 'Phản hồi Admin'
                        : 'Cửa hàng'}
                  </span>
                  <span className="font-mono">{formatDateTimeVi(m.createdAt)}</span>
                </div>
                <p className="whitespace-pre-wrap text-ink leading-relaxed">{m.body}</p>
              </div>
            ))}
          </div>

          {/* Reply composer */}
          <form onSubmit={handleSend} className="space-y-3 pt-3 border-t border-border-default">
            <div className="flex items-center justify-between">
              <label className="inline-flex items-center gap-2 text-xs font-medium text-ink cursor-pointer">
                <Switch
                  checked={isInternalNote}
                  onChange={(checked) => setIsInternalNote(checked)}
                />
                <span>
                  {isInternalNote
                    ? 'Ghi chú nội bộ (Shop KHÔNG thấy)'
                    : 'Phản hồi công khai tới Shop'}
                </span>
              </label>
            </div>
            <Textarea
              value={reply}
              onChange={(e) => setReply(e.target.value)}
              rows={3}
              placeholder={
                isInternalNote
                  ? 'Ghi chú kỹ thuật / đối soát nội bộ...'
                  : 'Nhập phản hồi gửi cho chủ cửa hàng...'
              }
            />
            <div className="flex justify-end">
              <Button
                type="submit"
                variant={isInternalNote ? 'secondary' : 'primary'}
                size="sm"
                leftIcon={
                  isInternalNote ? <Lock className="w-3.5 h-3.5" /> : <Send className="w-3.5 h-3.5" />
                }
                isLoading={isSending}
                disabled={!reply.trim()}
              >
                {isInternalNote ? 'Lưu ghi chú nội bộ' : 'Gửi phản hồi tới Shop'}
              </Button>
            </div>
          </form>
        </div>
      )}
    </Drawer>
  );
};
