import React, { useCallback, useEffect, useState } from 'react';
import {
  CheckCircle2,
  Lock,
  LogOut,
  MailCheck,
  RefreshCw,
  ShieldCheck,
  Unlock,
} from 'lucide-react';
import { reportingApi, type PlatformUserDto } from '@/domains/reporting';
import { AuditConfirmDialog, FilterToolbar, PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  DataTable,
  useToast,
  type DataTableColumn,
} from '@/shared/ui';
import { formatDateVi } from '@/shared/utils';

type UserConfirmAction =
  | { kind: 'LOCK'; user: PlatformUserDto }
  | { kind: 'UNLOCK'; user: PlatformUserDto }
  | { kind: 'LOGOUT_ALL'; user: PlatformUserDto };

const STATUS_BADGE: Record<string, { label: string; tone: 'success' | 'danger' | 'warning' }> = {
  ACTIVE: { label: 'Hoạt động', tone: 'success' },
  LOCKED: { label: 'Đã khóa', tone: 'danger' },
  DISABLED: { label: 'Vô hiệu hóa', tone: 'warning' },
};

export const PlatformUsersPage: React.FC = () => {
  const { toast } = useToast();
  const [users, setUsers] = useState<PlatformUserDto[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [search, setSearch] = useState('');
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [confirmAction, setConfirmAction] = useState<UserConfirmAction | null>(null);
  const [isSubmitting, setIsSubmitting] = useState(false);

  const loadUsers = useCallback(async () => {
    setIsLoading(true);
    try {
      const data = await reportingApi.listPlatformUsers({
        query: search.trim() || undefined,
        status: statusFilter,
        limit: 100,
      });
      setUsers(data);
    } catch (err) {
      toast.error('Không thể tải danh sách người dùng', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  }, [search, statusFilter, toast]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadUsers();
    }, 200);
    return () => window.clearTimeout(timer);
  }, [loadUsers]);

  const handleVerifyEmail = async (user: PlatformUserDto) => {
    setIsSubmitting(true);
    try {
      const updated = await reportingApi.verifyPlatformUserEmail(user.id);
      setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
      toast.success(`Đã kích hoạt email cho ${user.email}`);
    } catch (err) {
      toast.error('Không thể kích hoạt email', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const handleConfirmAction = async ({ reason }: { reason: string }) => {
    if (!confirmAction) return;
    setIsSubmitting(true);
    try {
      if (confirmAction.kind === 'LOCK' || confirmAction.kind === 'UNLOCK') {
        const nextStatus = confirmAction.kind === 'LOCK' ? 'LOCKED' : 'ACTIVE';
        const updated = await reportingApi.updatePlatformUserStatus(
          confirmAction.user.id,
          nextStatus,
          reason
        );
        setUsers((prev) => prev.map((u) => (u.id === updated.id ? updated : u)));
        toast.success(
          nextStatus === 'LOCKED'
            ? `Đã khóa tài khoản ${confirmAction.user.email}`
            : `Đã mở khóa tài khoản ${confirmAction.user.email}`
        );
      } else {
        await reportingApi.revokePlatformUserSessions(confirmAction.user.id, reason);
        setUsers((prev) =>
          prev.map((u) =>
            u.id === confirmAction.user.id ? { ...u, activeSessionCount: 0 } : u
          )
        );
        toast.success(`Đã đăng xuất tất cả thiết bị của ${confirmAction.user.email}`);
      }
      setConfirmAction(null);
    } catch (err) {
      toast.error('Thao tác thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsSubmitting(false);
    }
  };

  const columns: DataTableColumn<PlatformUserDto>[] = [
    {
      id: 'user',
      header: 'Người dùng',
      isMobilePrimary: true,
      cell: (u) => (
        <div className="min-w-0">
          <div className="flex items-center gap-2 flex-wrap">
            <span className="font-semibold text-sm text-ink truncate">
              {u.displayName || 'Chưa đặt tên'}
            </span>
            {u.isPlatformAdmin && (
              <Badge tone="info" size="sm">
                <ShieldCheck className="w-3 h-3 mr-1" />
                Admin Sàn
              </Badge>
            )}
          </div>
          <p className="text-xs text-ink-muted truncate">{u.email}</p>
        </div>
      ),
    },
    {
      id: 'emailVerified',
      header: 'Xác minh Email',
      cell: (u) =>
        u.emailVerified ? (
          <Badge tone="success" size="sm">
            <CheckCircle2 className="w-3 h-3 mr-1" />
            Đã xác minh
          </Badge>
        ) : (
          <Badge tone="warning" size="sm">
            Chưa xác minh
          </Badge>
        ),
    },
    {
      id: 'status',
      header: 'Trạng thái',
      cell: (u) => {
        const badge = STATUS_BADGE[u.status] || { label: u.status, tone: 'warning' as const };
        return (
          <Badge tone={badge.tone} size="sm" withDot>
            {badge.label}
          </Badge>
        );
      },
    },
    {
      id: 'usage',
      header: 'Cửa hàng / Phiên',
      cell: (u) => (
        <div className="text-xs font-mono tabular-nums text-ink-muted">
          <div>{u.ownedShopCount} shop sở hữu</div>
          <div>{u.activeSessionCount} phiên đang mở</div>
        </div>
      ),
    },
    {
      id: 'createdAt',
      header: 'Ngày tạo',
      hideOnMobile: true,
      cell: (u) => <span className="text-xs text-ink-muted">{formatDateVi(u.createdAt)}</span>,
    },
    {
      id: 'actions',
      header: 'Thao tác',
      align: 'right',
      isMobileAction: true,
      cell: (u) => (
        <div className="flex items-center justify-end gap-1.5 flex-wrap">
          {!u.emailVerified && (
            <Button
              size="sm"
              variant="secondary"
              disabled={isSubmitting}
              onClick={() => void handleVerifyEmail(u)}
            >
              <MailCheck className="w-3.5 h-3.5 mr-1" />
              Kích hoạt
            </Button>
          )}
          {u.activeSessionCount > 0 && !u.isPlatformAdmin && (
            <Button
              size="sm"
              variant="outline"
              disabled={isSubmitting}
              onClick={() => setConfirmAction({ kind: 'LOGOUT_ALL', user: u })}
            >
              <LogOut className="w-3.5 h-3.5 mr-1" />
              Đăng xuất hết
            </Button>
          )}
          {!u.isPlatformAdmin &&
            (u.status === 'ACTIVE' ? (
              <Button
                size="sm"
                variant="destructive"
                disabled={isSubmitting}
                onClick={() => setConfirmAction({ kind: 'LOCK', user: u })}
              >
                <Lock className="w-3.5 h-3.5 mr-1" />
                Khóa
              </Button>
            ) : (
              <Button
                size="sm"
                variant="secondary"
                disabled={isSubmitting}
                onClick={() => setConfirmAction({ kind: 'UNLOCK', user: u })}
              >
                <Unlock className="w-3.5 h-3.5 mr-1" />
                Mở khóa
              </Button>
            ))}
        </div>
      ),
    },
  ];

  return (
    <div className="space-y-6">
      <PageHeader
        title="Quản Lý Người Dùng"
        subtitle="Tìm kiếm tài khoản toàn sàn, kích hoạt email thủ công, khóa/mở khóa và thu hồi phiên đăng nhập."
        actions={
          <Button variant="outline" size="sm" onClick={() => void loadUsers()} disabled={isLoading}>
            <RefreshCw className={`w-4 h-4 mr-1.5 ${isLoading ? 'animate-spin' : ''}`} />
            Làm mới
          </Button>
        }
      />

      <FilterToolbar
        searchValue={search}
        onSearchChange={setSearch}
        searchPlaceholder="Tìm theo email hoặc tên hiển thị..."
        filters={[
          { id: 'ALL', label: 'Tất cả' },
          { id: 'ACTIVE', label: 'Hoạt động' },
          { id: 'LOCKED', label: 'Đã khóa' },
          { id: 'DISABLED', label: 'Vô hiệu hóa' },
        ]}
        activeFilterId={statusFilter}
        onFilterChange={setStatusFilter}
      />

      <DataTable
        columns={columns}
        data={users}
        getRowKey={(u) => u.id}
        isLoading={isLoading}
        emptyTitle="Không tìm thấy người dùng nào"
        emptyDescription="Thử thay đổi từ khóa tìm kiếm hoặc bộ lọc trạng thái."
      />

      <AuditConfirmDialog
        isOpen={Boolean(confirmAction)}
        onClose={() => setConfirmAction(null)}
        onConfirm={handleConfirmAction}
        isLoading={isSubmitting}
        variant={confirmAction?.kind === 'UNLOCK' ? 'primary' : 'danger'}
        title={
          confirmAction?.kind === 'LOCK'
            ? `Khóa tài khoản ${confirmAction.user.email}`
            : confirmAction?.kind === 'UNLOCK'
              ? `Mở khóa tài khoản ${confirmAction.user.email}`
              : `Đăng xuất tất cả thiết bị (${confirmAction?.user.email ?? ''})`
        }
        description={
          confirmAction?.kind === 'LOCK'
            ? 'Tài khoản bị khóa sẽ không thể đăng nhập và toàn bộ phiên hiện tại sẽ bị thu hồi ngay lập tức.'
            : confirmAction?.kind === 'UNLOCK'
              ? 'Tài khoản sẽ được khôi phục quyền đăng nhập bình thường.'
              : 'Thu hồi toàn bộ refresh token và phiên đăng nhập đang mở của tài khoản này.'
        }
        confirmLabel={
          confirmAction?.kind === 'LOCK'
            ? 'Khóa tài khoản'
            : confirmAction?.kind === 'UNLOCK'
              ? 'Mở khóa'
              : 'Thu hồi phiên'
        }
      />
    </div>
  );
};
