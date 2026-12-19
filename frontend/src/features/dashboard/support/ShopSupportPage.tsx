import React, { useCallback, useEffect, useState } from 'react';
import { useOutletContext } from 'react-router-dom';
import { LifeBuoy, Plus, RefreshCw } from 'lucide-react';
import {
  TICKET_CATEGORY_LABELS,
  TICKET_PRIORITY_LABELS,
  TICKET_STATUS_LABELS,
  ticketApi,
  ticketPriorityTone,
  ticketStatusTone,
  type SupportTicketSummaryDto,
  type TicketStatus,
} from '@/domains/support';
import type { Shop } from '@/domains/tenant';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  EmptyState,
  LoadingState,
  SegmentedControl,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';
import { CreateTicketDialog } from './CreateTicketDialog';
import { TicketDetailDrawer } from './TicketDetailDrawer';

export const ShopSupportPage: React.FC = () => {
  const { shop } = useOutletContext<{ shop: Shop }>();
  const { toast } = useToast();
  const [statusFilter, setStatusFilter] = useState<'ALL' | TicketStatus>('ALL');
  const [tickets, setTickets] = useState<SupportTicketSummaryDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [selectedTicketId, setSelectedTicketId] = useState<string | null>(null);

  const loadTickets = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await ticketApi.listShopTickets(
        shop.id,
        statusFilter === 'ALL' ? undefined : statusFilter
      );
      setTickets(data);
    } catch (err) {
      toast.error('Không thể tải danh sách yêu cầu hỗ trợ', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [shop.id, statusFilter, toast]);

  useEffect(() => {
    loadTickets();
  }, [loadTickets]);

  return (
    <div className="space-y-6">
      <PageHeader
        title="Hỗ trợ & Báo lỗi hệ thống"
        subtitle="Gửi thắc mắc, báo sự cố kỹ thuật hoặc yêu cầu mở khóa/gia hạn trực tiếp tới quản trị nền tảng DịpXinh."
        actions={
          <div className="flex items-center gap-2">
            <Button
              variant="outline"
              size="sm"
              leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
              onClick={loadTickets}
            >
              Làm mới
            </Button>
            <Button
              variant="primary"
              size="sm"
              leftIcon={<Plus className="w-4 h-4" />}
              onClick={() => setIsCreateOpen(true)}
            >
              Gửi yêu cầu mới
            </Button>
          </div>
        }
      />

      <SegmentedControl
        value={statusFilter}
        onChange={(v) => setStatusFilter(v as 'ALL' | TicketStatus)}
        options={[
          { value: 'ALL', label: 'Tất cả' },
          { value: 'OPEN', label: 'Mới mở' },
          { value: 'WAITING_SHOP', label: 'Chờ shop phản hồi' },
          { value: 'IN_PROGRESS', label: 'Đang xử lý' },
          { value: 'RESOLVED', label: 'Đã giải quyết' },
        ]}
      />

      <Card className="border-border-default bg-surface">
        <CardContent className="p-0">
          {isLoading ? (
            <div className="p-8">
              <LoadingState message="Đang tải danh sách yêu cầu..." />
            </div>
          ) : tickets.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<LifeBuoy className="w-8 h-8" />}
                title="Chưa có yêu cầu hỗ trợ nào"
                description="Nếu gặp lỗi hệ thống hoặc cần hỗ trợ gói cước, bấm Gửi yêu cầu mới để đội ngũ DịpXinh xử lý ngay."
                actionLabel="Gửi yêu cầu đầu tiên"
                onAction={() => setIsCreateOpen(true)}
              />
            </div>
          ) : (
            <div className="divide-y divide-border-subtle">
              {tickets.map((t) => (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => setSelectedTicketId(t.id)}
                  className="w-full text-left p-4 hover:bg-surface-subtle/60 transition-colors flex flex-col sm:flex-row sm:items-center justify-between gap-3 cursor-pointer"
                >
                  <div className="space-y-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-mono text-xs font-semibold text-primary">
                        {t.ticketCode}
                      </span>
                      <Badge tone={ticketStatusTone(t.status)} size="sm" withDot>
                        {TICKET_STATUS_LABELS[t.status]}
                      </Badge>
                      <Badge tone={ticketPriorityTone(t.priority)} size="sm">
                        {TICKET_PRIORITY_LABELS[t.priority]}
                      </Badge>
                    </div>
                    <p className="text-sm font-medium text-ink truncate">{t.subject}</p>
                    <p className="text-xs text-ink-muted">
                      {TICKET_CATEGORY_LABELS[t.category]}
                    </p>
                  </div>
                  <div className="text-xs font-mono text-ink-muted shrink-0 tabular-nums">
                    Cập nhật: {formatDateTimeVi(t.updatedAt)}
                  </div>
                </button>
              ))}
            </div>
          )}
        </CardContent>
      </Card>

      <CreateTicketDialog
        isOpen={isCreateOpen}
        onClose={() => setIsCreateOpen(false)}
        shopId={shop.id}
        onCreated={(created) => {
          loadTickets();
          setSelectedTicketId(created.id);
        }}
      />

      <TicketDetailDrawer
        shopId={shop.id}
        ticketId={selectedTicketId}
        onClose={() => setSelectedTicketId(null)}
        onUpdated={loadTickets}
      />
    </div>
  );
};
