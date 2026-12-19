import React, { useCallback, useEffect, useState } from 'react';
import { LifeBuoy, RefreshCw, Search, Sparkles } from 'lucide-react';
import {
  TICKET_CATEGORY_LABELS,
  TICKET_PRIORITY_LABELS,
  TICKET_STATUS_LABELS,
  ticketApi,
  ticketPriorityTone,
  ticketStatusTone,
  type SupportTicketSummaryDto,
  type TicketPriority,
  type TicketStatus,
} from '@/domains/support';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  EmptyState,
  Input,
  LoadingState,
  Select,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';
import { PlatformTicketDetailDrawer } from './PlatformTicketDetailDrawer';

export const PlatformTicketsPage: React.FC = () => {
  const { toast } = useToast();
  const [tickets, setTickets] = useState<SupportTicketSummaryDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [statusFilter, setStatusFilter] = useState<'' | TicketStatus>('');
  const [priorityFilter, setPriorityFilter] = useState<'' | TicketPriority>('');
  const [query, setQuery] = useState('');
  const [selectedTicketId, setSelectedTicketId] = useState<string | null>(null);

  const loadTickets = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await ticketApi.listPlatformTickets({
        status: statusFilter || undefined,
        priority: priorityFilter || undefined,
        q: query.trim() || undefined,
      });
      setTickets(data);
    } catch (err) {
      toast.error('Không thể tải danh sách Support Tickets', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [priorityFilter, query, statusFilter, toast]);

  useEffect(() => {
    loadTickets();
  }, [loadTickets]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Hỗ trợ & Khiếu nại (Support Tickets)"
        subtitle="Tiếp nhận yêu cầu từ các cửa hàng kèm kết quả phân loại tự động bởi AI Auto-Triage."
        actions={
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
            onClick={loadTickets}
          >
            Làm mới
          </Button>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
        <div className="sm:col-span-2">
          <Input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            leftIcon={<Search className="w-4 h-4" />}
            placeholder="Tìm theo mã ticket hoặc tiêu đề..."
          />
        </div>
        <Select
          value={statusFilter}
          onChange={(e) => setStatusFilter(e.target.value as '' | TicketStatus)}
          options={[
            { value: '', label: 'Tất cả trạng thái' },
            ...(Object.keys(TICKET_STATUS_LABELS) as TicketStatus[]).map((k) => ({
              value: k,
              label: TICKET_STATUS_LABELS[k],
            })),
          ]}
        />
        <Select
          value={priorityFilter}
          onChange={(e) => setPriorityFilter(e.target.value as '' | TicketPriority)}
          options={[
            { value: '', label: 'Tất cả ưu tiên' },
            ...(Object.keys(TICKET_PRIORITY_LABELS) as TicketPriority[]).map((k) => ({
              value: k,
              label: TICKET_PRIORITY_LABELS[k],
            })),
          ]}
        />
      </div>

      <Card className="border-border-default bg-surface">
        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-8">
              <LoadingState message="Đang tải danh sách tickets..." />
            </div>
          ) : tickets.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<LifeBuoy className="w-8 h-8" />}
                title="Không có ticket nào phù hợp"
                description="Hiện chưa có yêu cầu hỗ trợ cần xử lý theo bộ lọc đã chọn."
              />
            </div>
          ) : (
            <div className="divide-y divide-border-subtle">
              {tickets.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setSelectedTicketId(t.id)}
                  className="w-full text-left p-4 hover:bg-surface-subtle/60 transition-colors flex flex-col md:flex-row md:items-center justify-between gap-3 cursor-pointer"
                >
                  <div className="space-y-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-xs font-semibold text-primary">
                        {t.ticketCode}
                      </span>
                      <span className="text-xs font-semibold text-ink">{t.shopName || 'Shop'}</span>
                      <Badge tone={ticketStatusTone(t.status)} size="sm" withDot>
                        {TICKET_STATUS_LABELS[t.status]}
                      </Badge>
                      <Badge tone={ticketPriorityTone(t.priority)} size="sm">
                        {TICKET_PRIORITY_LABELS[t.priority]}
                      </Badge>
                      {t.aiTriageResult && (
                        <Badge tone="info" size="sm">
                          <Sparkles className="w-3 h-3 mr-1 inline" />
                          AI: {TICKET_PRIORITY_LABELS[t.aiTriageResult.suggestedPriority]}
                        </Badge>
                      )}
                    </div>
                    <p className="text-sm font-medium text-ink truncate">{t.subject}</p>
                    <p className="text-xs text-ink-muted">
                      {TICKET_CATEGORY_LABELS[t.category]}
                    </p>
                  </div>
                  <div className="text-xs font-mono text-ink-muted shrink-0 tabular-nums">
                    {formatDateTimeVi(t.updatedAt)}
                  </div>
                </button>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      <PlatformTicketDetailDrawer
        ticketId={selectedTicketId}
        onClose={() => setSelectedTicketId(null)}
        onUpdated={loadTickets}
      />
    </div>
  );
};
