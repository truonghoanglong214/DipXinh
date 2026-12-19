import React, { useCallback, useEffect, useState } from 'react';
import { MailCheck, MailWarning, Megaphone, RefreshCw, RotateCcw, Send, ShieldCheck } from 'lucide-react';
import {
  reportingApi,
  type AuditLogDto,
  type OutboxEventDto,
  type OutboxSummaryDto,
  type PlatformShopDto,
} from '@/domains/reporting';
import { AuditConfirmDialog, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  DataTable,
  Dialog,
  FormField,
  Input,
  Select,
  Tabs,
  Textarea,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

type OutboxFilter = 'ALL' | 'PENDING' | 'PROCESSING' | 'PUBLISHED' | 'FAILED';

export const PlatformSystemPage: React.FC = () => {
  const { toast } = useToast();
  const [activeTab, setActiveTab] = useState<'outbox' | 'audit' | 'broadcast'>('outbox');
  const [statusFilter, setStatusFilter] = useState<OutboxFilter>('ALL');
  const [outbox, setOutbox] = useState<OutboxSummaryDto | null>(null);
  const [auditLogs, setAuditLogs] = useState<AuditLogDto[]>([]);
  const [selectedAudit, setSelectedAudit] = useState<AuditLogDto | null>(null);
  const [shops, setShops] = useState<PlatformShopDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [retryingId, setRetryingId] = useState<string | null>(null);

  // Test SMTP state
  const [testEmail, setTestEmail] = useState('');
  const [isSendingTest, setIsSendingTest] = useState(false);

  // Broadcast state
  const [broadcastScope, setBroadcastScope] = useState<'ALL_ACTIVE_SHOPS' | 'SINGLE_SHOP'>('ALL_ACTIVE_SHOPS');
  const [broadcastShopId, setBroadcastShopId] = useState('');
  const [broadcastTitle, setBroadcastTitle] = useState('');
  const [broadcastMessage, setBroadcastMessage] = useState('');
  const [isConfirmBroadcastOpen, setIsConfirmBroadcastOpen] = useState(false);
  const [isBroadcasting, setIsBroadcasting] = useState(false);

  const loadData = useCallback(async () => {
    setIsLoading(true);
    try {
      const [outboxRes, logsRes, shopsRes] = await Promise.all([
        reportingApi.getPlatformOutbox({ status: statusFilter, limit: 50 }),
        reportingApi.getPlatformAuditLogs(50),
        reportingApi.listPlatformShops(),
      ]);
      setOutbox(outboxRes);
      setAuditLogs(logsRes);
      setShops(shopsRes);
      if (!broadcastShopId && shopsRes.length > 0) {
        setBroadcastShopId(shopsRes[0].id);
      }
    } catch (err) {
      toast.error('Không thể tải dữ liệu hệ thống', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [statusFilter, toast]);

  useEffect(() => {
    loadData();
  }, [loadData]);

  const handleRetry = async (eventId: string) => {
    setRetryingId(eventId);
    try {
      await reportingApi.retryPlatformOutboxEvent(eventId);
      toast.success('Đã đưa sự kiện vào hàng đợi gửi lại');
      await loadData();
    } catch (err) {
      toast.error('Không thể thử gửi lại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setRetryingId(null);
    }
  };

  const handleSendTestEmail = async (e: React.FormEvent) => {
    e.preventDefault();
    const target = testEmail.trim();
    if (!target) {
      toast.error('Vui lòng nhập email nhận');
      return;
    }
    setIsSendingTest(true);
    try {
      await reportingApi.sendPlatformTestEmail(target);
      toast.success(`Đã đưa email kiểm tra tới ${target} vào hàng đợi Outbox`);
      setTestEmail('');
      await loadData();
    } catch (err) {
      toast.error('Không thể gửi email thử', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSendingTest(false);
    }
  };

  const handleBroadcastSubmit = async () => {
    setIsBroadcasting(true);
    try {
      const res = await reportingApi.broadcastPlatformAnnouncement({
        targetScope: broadcastScope,
        shopId: broadcastScope === 'SINGLE_SHOP' ? broadcastShopId : undefined,
        title: broadcastTitle.trim(),
        message: broadcastMessage.trim(),
      });
      toast.success(`Đã gửi thông báo tới ${res.recipientCount} quản trị viên (${res.shopCount} shop)`);
      setBroadcastTitle('');
      setBroadcastMessage('');
      setIsConfirmBroadcastOpen(false);
      await loadData();
    } catch (err) {
      toast.error('Không thể gửi thông báo sàn', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsBroadcasting(false);
    }
  };

  const outboxColumns: DataTableColumn<OutboxEventDto>[] = [
    {
      id: 'createdAt',
      header: 'Thời gian',
      cell: (row) => (
        <span className="font-mono text-xs text-ink-muted whitespace-nowrap">
          {formatDateTimeVi(row.createdAt)}
        </span>
      ),
    },
    {
      id: 'eventType',
      header: 'Loại sự kiện',
      isMobilePrimary: true,
      cell: (row) => (
        <span className="font-mono text-xs font-medium text-ink">{row.eventType}</span>
      ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (row) => {
        const tone =
          row.status === 'PUBLISHED'
            ? 'success'
            : row.status === 'FAILED'
              ? 'danger'
              : row.status === 'PROCESSING'
                ? 'info'
                : 'warning';
        return (
          <Badge tone={tone} size="sm" withDot>
            {row.status}
          </Badge>
        );
      },
    },
    {
      id: 'attempts',
      header: 'Số lần thử',
      align: 'center',
      cell: (row) => (
        <span className="font-mono text-xs tabular-nums text-ink-muted">{row.attempts}</span>
      ),
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      isMobileAction: true,
      cell: (row) =>
        row.status === 'FAILED' ? (
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RotateCcw className="h-3.5 w-3.5" />}
            isLoading={retryingId === row.id}
            onClick={() => handleRetry(row.id)}
          >
            Thử gửi lại
          </Button>
        ) : (
          <span className="text-xs text-ink-subtle">—</span>
        ),
    },
  ];

  const auditColumns: DataTableColumn<AuditLogDto>[] = [
    {
      id: 'createdAt',
      header: 'Thời gian',
      cell: (row) => (
        <span className="font-mono text-xs text-ink-muted whitespace-nowrap">
          {formatDateTimeVi(row.createdAt)}
        </span>
      ),
    },
    {
      id: 'action',
      header: 'Hành động',
      isMobilePrimary: true,
      cell: (row) => (
        <Badge tone="neutral" size="sm" className="font-mono">
          {row.action}
        </Badge>
      ),
    },
    {
      id: 'shopName',
      header: 'Cửa hàng',
      cell: (row) => (
        <span className="text-xs font-medium text-ink">{row.shopName || 'Nền tảng'}</span>
      ),
    },
    {
      id: 'actorEmail',
      header: 'Người thực hiện',
      cell: (row) => (
        <span className="text-xs text-ink-muted">{row.actorEmail || 'Hệ thống'}</span>
      ),
    },
    {
      id: 'entity',
      header: 'Đối tượng',
      hideOnMobile: true,
      cell: (row) => (
        <span className="font-mono text-[11px] text-ink-subtle">
          {row.entityType}
          {row.entityId ? ` · ${row.entityId.slice(0, 8)}` : ''}
        </span>
      ),
    },
    {
      id: 'details',
      header: '',
      align: 'right',
      cell: (row) =>
        row.beforeData || row.afterData ? (
          <Button
            variant="ghost"
            size="sm"
            onClick={(e) => {
              e.stopPropagation();
              setSelectedAudit(row);
            }}
          >
            Chi tiết
          </Button>
        ) : null,
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Hệ thống Email & Nhật ký Kiểm toán"
        subtitle="Theo dõi hàng đợi Email Outbox (SMTP), xử lý sự kiện lỗi và kiểm toán thao tác quản trị."
        actions={
          <Button
            variant="outline"
            size="sm"
            leftIcon={<RefreshCw className="h-3.5 w-3.5" />}
            onClick={loadData}
            disabled={isLoading}
          >
            Làm mới
          </Button>
        }
      />

      {/* Outbox KPI Strip */}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <Card className="border-border-default bg-surface">
          <CardContent className="p-4">
            <p className="text-xs text-ink-muted">Đang chờ (PENDING)</p>
            <p className="mt-1 font-mono text-2xl font-semibold tabular-nums text-status-warning-text">
              {outbox?.pendingCount ?? 0}
            </p>
          </CardContent>
        </Card>
        <Card className="border-border-default bg-surface">
          <CardContent className="p-4">
            <p className="text-xs text-ink-muted">Đang xử lý (PROCESSING)</p>
            <p className="mt-1 font-mono text-2xl font-semibold tabular-nums text-status-info-text">
              {outbox?.processingCount ?? 0}
            </p>
          </CardContent>
        </Card>
        <Card className="border-border-default bg-surface">
          <CardContent className="p-4">
            <p className="text-xs text-ink-muted">Đã gửi (PUBLISHED)</p>
            <p className="mt-1 font-mono text-2xl font-semibold tabular-nums text-status-success-text">
              {outbox?.publishedCount ?? 0}
            </p>
          </CardContent>
        </Card>
        <Card className="border-status-danger-border bg-status-danger-soft/40">
          <CardContent className="p-4">
            <div className="flex items-center justify-between">
              <p className="text-xs font-medium text-status-danger-text">Lỗi gửi (FAILED)</p>
              <MailWarning className="h-4 w-4 text-status-danger" aria-hidden="true" />
            </div>
            <p className="mt-1 font-mono text-2xl font-semibold tabular-nums text-status-danger-text">
              {outbox?.failedCount ?? 0}
            </p>
          </CardContent>
        </Card>
      </div>

      <Tabs
        activeId={activeTab}
        onChange={(id) => setActiveTab(id as 'outbox' | 'audit' | 'broadcast')}
        items={[
          {
            id: 'outbox',
            label: 'Hàng đợi Email (Outbox)',
            count: outbox?.failedCount || undefined,
          },
          {
            id: 'audit',
            label: 'Nhật ký Kiểm toán (Audit Logs)',
            icon: <ShieldCheck className="h-3.5 w-3.5" />,
          },
          {
            id: 'broadcast',
            label: 'Thông báo Sàn (Broadcast)',
            icon: <Megaphone className="h-3.5 w-3.5" />,
          },
        ]}
      />

      {activeTab === 'outbox' ? (
        <div className="space-y-4">
          <Card className="border-border-default bg-surface">
            <CardContent className="p-4">
              <form
                onSubmit={handleSendTestEmail}
                className="flex flex-col gap-3 sm:flex-row sm:items-end"
              >
                <div className="flex-1">
                  <FormField
                    label="Kiểm tra gửi Email (SMTP Test)"
                    helperText="Đẩy 1 email thử qua Outbox để kiểm tra cấu hình SMTP thực tế trên server."
                  >
                    <Input
                      type="email"
                      value={testEmail}
                      onChange={(e) => setTestEmail(e.target.value)}
                      placeholder="nhap-email-nhan@domain.com"
                      required
                    />
                  </FormField>
                </div>
                <Button
                  type="submit"
                  variant="primary"
                  size="sm"
                  isLoading={isSendingTest}
                  leftIcon={<MailCheck className="h-4 w-4" />}
                >
                  Gửi email thử
                </Button>
              </form>
            </CardContent>
          </Card>

          <div className="flex justify-end">
            <Select
              value={statusFilter}
              onChange={(e) => setStatusFilter(e.target.value as OutboxFilter)}
              aria-label="Lọc trạng thái outbox"
              className="w-52"
            >
              <option value="ALL">Tất cả trạng thái</option>
              <option value="PENDING">PENDING</option>
              <option value="PROCESSING">PROCESSING</option>
              <option value="PUBLISHED">PUBLISHED</option>
              <option value="FAILED">FAILED (Cần xử lý)</option>
            </Select>
          </div>
          <Card className="border-border-default bg-surface overflow-hidden">
            <DataTable
              data={outbox?.items ?? []}
              columns={outboxColumns}
              getRowKey={(row) => row.id}
              isLoading={isLoading}
              emptyTitle="Không có sự kiện outbox nào"
            />
          </Card>
        </div>
      ) : activeTab === 'audit' ? (
        <>
          <Card className="border-border-default bg-surface overflow-hidden">
            <DataTable
              data={auditLogs}
              columns={auditColumns}
              getRowKey={(row) => row.id}
              isLoading={isLoading}
              emptyTitle="Chưa có bản ghi kiểm toán nào"
            />
          </Card>

          <Dialog
            isOpen={Boolean(selectedAudit)}
            onClose={() => setSelectedAudit(null)}
            maxWidth="lg"
            title={`Chi tiết Audit: ${selectedAudit?.action || ''}`}
            description={
              selectedAudit
                ? `${selectedAudit.shopName || 'Nền tảng'} · ${selectedAudit.actorEmail || 'Hệ thống'}`
                : undefined
            }
          >
            {selectedAudit && (
              <div className="space-y-3 text-xs">
                <div>
                  <span className="font-semibold text-ink-muted block mb-1">Dữ liệu trước (beforeData)</span>
                  <pre className="p-3 rounded-lg bg-surface-subtle border border-border-default font-mono text-[11px] overflow-x-auto whitespace-pre-wrap">
                    {selectedAudit.beforeData || '—'}
                  </pre>
                </div>
                <div>
                  <span className="font-semibold text-ink-muted block mb-1">Dữ liệu sau (afterData)</span>
                  <pre className="p-3 rounded-lg bg-surface-subtle border border-border-default font-mono text-[11px] overflow-x-auto whitespace-pre-wrap">
                    {selectedAudit.afterData || '—'}
                  </pre>
                </div>
              </div>
            )}
          </Dialog>
        </>
      ) : (
        <Card className="border-border-default bg-surface">
          <CardContent className="p-5 space-y-4 max-w-2xl">
            <div>
              <h3 className="text-base font-semibold text-ink">Gửi Thông báo tới Chủ cửa hàng</h3>
              <p className="text-xs text-ink-muted mt-0.5">
                Thông báo sẽ xuất hiện ngay tại chuông thông báo (In-App) trên Dashboard của các chủ shop.
              </p>
            </div>
            <FormField label="Phạm vi gửi">
              <Select
                value={broadcastScope}
                onChange={(e) =>
                  setBroadcastScope(e.target.value as 'ALL_ACTIVE_SHOPS' | 'SINGLE_SHOP')
                }
              >
                <option value="ALL_ACTIVE_SHOPS">Tất cả cửa hàng đang hoạt động (ACTIVE)</option>
                <option value="SINGLE_SHOP">Một cửa hàng cụ thể</option>
              </Select>
            </FormField>

            {broadcastScope === 'SINGLE_SHOP' && (
              <FormField label="Chọn cửa hàng nhận" required>
                <Select
                  value={broadcastShopId}
                  onChange={(e) => setBroadcastShopId(e.target.value)}
                >
                  {shops.map((s) => (
                    <option key={s.id} value={s.id}>
                      {s.name} (/{s.slug}) — {s.ownerEmail}
                    </option>
                  ))}
                </Select>
              </FormField>
            )}

            <FormField label="Tiêu đề thông báo" required>
              <Input
                value={broadcastTitle}
                onChange={(e) => setBroadcastTitle(e.target.value)}
                placeholder="VD: Thông báo bảo trì hệ thống 23:00 tối nay"
                maxLength={120}
              />
            </FormField>

            <FormField label="Nội dung chi tiết" required>
              <Textarea
                rows={4}
                value={broadcastMessage}
                onChange={(e) => setBroadcastMessage(e.target.value)}
                placeholder="Nhập nội dung hướng dẫn, bảo trì hoặc nhắc gia hạn..."
                maxLength={1000}
              />
            </FormField>

            <div className="flex justify-end pt-2">
              <Button
                variant="primary"
                leftIcon={<Send className="h-4 w-4" />}
                disabled={
                  !broadcastTitle.trim() ||
                  !broadcastMessage.trim() ||
                  (broadcastScope === 'SINGLE_SHOP' && !broadcastShopId)
                }
                onClick={() => setIsConfirmBroadcastOpen(true)}
              >
                Gửi thông báo sàn
              </Button>
            </div>
          </CardContent>
        </Card>
      )}

      <AuditConfirmDialog
        isOpen={isConfirmBroadcastOpen}
        onClose={() => setIsConfirmBroadcastOpen(false)}
        onConfirm={handleBroadcastSubmit}
        isLoading={isBroadcasting}
        minReasonLength={0}
        variant="primary"
        title="Xác nhận gửi Thông báo Sàn?"
        description={
          broadcastScope === 'ALL_ACTIVE_SHOPS'
            ? 'Thông báo sẽ được gửi tới toàn bộ chủ cửa hàng đang hoạt động.'
            : 'Thông báo sẽ được gửi tới quản lý của cửa hàng đã chọn.'
        }
        confirmLabel="Gửi ngay"
      />
    </div>
  );
};
