import React, { useEffect, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ArrowLeft,
  KeyRound,
  Laptop,
  LogOut,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Trash2,
} from 'lucide-react';
import { authApi, useAuth, type AuthSessionItem } from '@/domains/auth';
import { PageHeader } from '@/shared/patterns';
import {
  Badge,
  Button,
  Card,
  CardContent,
  ConfirmDialog,
  FormField,
  Input,
  LoadingState,
  useToast,
} from '@/shared/ui';
import { formatDateTimeVi } from '@/shared/utils';

/**
 * Account Security & Active Device Sessions page (`/account/security`, Phase 1 BE Slice P1.3).
 */
export const AccountSessionsPage: React.FC = () => {
  const navigate = useNavigate();
  const { user, logout } = useAuth();
  const { toast } = useToast();

  const [sessions, setSessions] = useState<AuthSessionItem[]>([]);
  const [isLoading, setIsLoading] = useState(true);
  const [revokingId, setRevokingId] = useState<string | null>(null);
  const [confirmRevokeSession, setConfirmRevokeSession] = useState<AuthSessionItem | null>(null);
  const [confirmRevokeAll, setConfirmRevokeAll] = useState(false);

  const [currentPassword, setCurrentPassword] = useState('');
  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [passwordError, setPasswordError] = useState<string | null>(null);
  const [isChangingPassword, setIsChangingPassword] = useState(false);

  const loadSessions = async () => {
    setIsLoading(true);
    try {
      const list = await authApi.listMySessions();
      setSessions(list);
    } catch (err) {
      toast.error('Không thể tải danh sách thiết bị', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setIsLoading(false);
    }
  };

  useEffect(() => {
    loadSessions();
  }, []);

  const handleRevokeOne = async () => {
    if (!confirmRevokeSession) return;
    setRevokingId(confirmRevokeSession.id);
    try {
      await authApi.revokeSession(confirmRevokeSession.id);
      setSessions((prev) => prev.filter((s) => s.id !== confirmRevokeSession.id));
      toast.success('Đã thu hồi phiên đăng nhập', {
        description: confirmRevokeSession.deviceLabel,
      });
    } catch (err) {
      toast.error('Thu hồi phiên thất bại', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setRevokingId(null);
      setConfirmRevokeSession(null);
    }
  };

  const handleRevokeOthers = async () => {
    setRevokingId('ALL');
    try {
      await authApi.logoutAllSessions();
      toast.success('Đã đăng xuất tất cả phiên đăng nhập. Vui lòng đăng nhập lại.');
      await logout();
      navigate('/login', { replace: true });
    } catch (err) {
      toast.error('Không thể đăng xuất các thiết bị khác', {
        description: err instanceof Error ? err.message : undefined,
      });
    } finally {
      setRevokingId(null);
      setConfirmRevokeAll(false);
    }
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setPasswordError(null);
    if (newPassword.length < 8) {
      setPasswordError('Mật khẩu mới phải có ít nhất 8 ký tự.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setPasswordError('Mật khẩu xác nhận chưa khớp.');
      return;
    }
    setIsChangingPassword(true);
    try {
      await authApi.changePassword({ currentPassword, newPassword });
      setCurrentPassword('');
      setNewPassword('');
      setConfirmPassword('');
      toast.success('Đổi mật khẩu thành công', {
        description: 'Mọi phiên đăng nhập cũ đã được thu hồi. Vui lòng đăng nhập lại.',
      });
      await logout();
      navigate('/login', { replace: true });
    } catch (err) {
      setPasswordError(err instanceof Error ? err.message : 'Đổi mật khẩu thất bại.');
    } finally {
      setIsChangingPassword(false);
    }
  };

  const otherSessionsCount = sessions.filter((s) => !s.isCurrent).length;

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans py-8 px-4 sm:px-6">
      <div className="max-w-3xl mx-auto space-y-6">
        <PageHeader
          backAction={
            <button
              type="button"
              onClick={() => navigate(-1)}
              className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink cursor-pointer"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              Quay lại
            </button>
          }
          title="Bảo mật & Phiên đăng nhập"
          subtitle={`Quản lý các thiết bị đang giữ phiên đăng nhập của ${user?.email || 'tài khoản của bạn'}.`}
          badge={
            <Badge tone="success" size="sm" withDot>
              HttpOnly Rotation
            </Badge>
          }
          actions={
            <>
              <Button
                variant="outline"
                size="sm"
                leftIcon={<RefreshCw className="w-3.5 h-3.5" />}
                onClick={loadSessions}
                disabled={isLoading}
              >
                Làm mới
              </Button>
              {otherSessionsCount > 0 && (
                <Button
                  variant="destructive"
                  size="sm"
                  leftIcon={<LogOut className="w-3.5 h-3.5" />}
                  onClick={() => setConfirmRevokeAll(true)}
                >
                  Đăng xuất {otherSessionsCount} thiết bị khác
                </Button>
              )}
            </>
          }
        />

        <Card>
          <CardContent className="p-5 sm:p-6">
            {isLoading ? (
              <LoadingState message="Đang tải danh sách thiết bị đang hoạt động..." />
            ) : sessions.length === 0 ? (
              <p className="text-sm text-ink-muted text-center py-8">
                Không có phiên đăng nhập nào đang hoạt động.
              </p>
            ) : (
              <ul className="divide-y divide-border-subtle">
                {sessions.map((session) => {
                  const isMobile = /iphone|android|mobile/i.test(
                    `${session.deviceLabel} ${session.userAgent}`
                  );
                  return (
                    <li
                      key={session.id}
                      className="py-4 first:pt-0 last:pb-0 flex flex-col sm:flex-row sm:items-center justify-between gap-4"
                    >
                      <div className="flex items-start gap-3.5 min-w-0">
                        <div className="w-10 h-10 rounded-xl bg-surface-subtle border border-border-default flex items-center justify-center text-ink-muted shrink-0">
                          {isMobile ? (
                            <Smartphone className="w-5 h-5" />
                          ) : (
                            <Laptop className="w-5 h-5" />
                          )}
                        </div>
                        <div className="min-w-0 space-y-1">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="text-sm font-semibold text-ink">
                              {session.deviceLabel}
                            </span>
                            {session.isCurrent && (
                              <Badge tone="primary" size="sm">
                                Thiết bị này
                              </Badge>
                            )}
                          </div>
                          <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-ink-muted">
                            {session.ipAddress && <span className="font-mono">IP: {session.ipAddress}</span>}
                            <span>Hoạt động gần nhất: {formatDateTimeVi(session.lastUsedAt)}</span>
                          </div>
                          <p className="text-[11px] text-ink-subtle">
                            Đăng nhập lúc {formatDateTimeVi(session.createdAt)} · Hết hạn tối đa{' '}
                            {formatDateTimeVi(session.expiresAt)}
                          </p>
                        </div>
                      </div>

                      {!session.isCurrent && (
                        <Button
                          variant="outline"
                          size="sm"
                          isLoading={revokingId === session.id}
                          leftIcon={<Trash2 className="w-3.5 h-3.5 text-status-danger" />}
                          onClick={() => setConfirmRevokeSession(session)}
                          className="shrink-0"
                        >
                          Thu hồi phiên
                        </Button>
                      )}
                    </li>
                  );
                })}
              </ul>
            )}
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 sm:p-6">
            <div className="flex items-center gap-2.5 mb-4">
              <KeyRound className="w-4 h-4 text-primary" />
              <h2 className="text-sm font-semibold text-ink">Đổi mật khẩu tài khoản</h2>
            </div>
            <form onSubmit={handleChangePassword} className="grid grid-cols-1 sm:grid-cols-3 gap-4 items-end">
              <FormField label="Mật khẩu hiện tại" required>
                <Input
                  id="current-password"
                  type="password"
                  autoComplete="current-password"
                  value={currentPassword}
                  onChange={(e) => setCurrentPassword(e.target.value)}
                  required
                />
              </FormField>
              <FormField label="Mật khẩu mới" required>
                <Input
                  id="new-password"
                  type="password"
                  autoComplete="new-password"
                  minLength={6}
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  required
                />
              </FormField>
              <FormField label="Nhập lại mật khẩu mới" required>
                <Input
                  id="confirm-password"
                  type="password"
                  autoComplete="new-password"
                  minLength={6}
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  required
                />
              </FormField>
              {passwordError && (
                <p role="alert" className="sm:col-span-3 text-xs text-status-danger-text">
                  {passwordError}
                </p>
              )}
              <div className="sm:col-span-3 flex justify-end">
                <Button type="submit" variant="primary" size="sm" isLoading={isChangingPassword}>
                  Cập nhật mật khẩu
                </Button>
              </div>
            </form>
          </CardContent>
        </Card>

        <div className="p-4 rounded-xl bg-surface-subtle border border-border-default flex items-start gap-3 text-xs text-ink-muted">
          <ShieldCheck className="w-4 h-4 text-primary shrink-0 mt-0.5" />
          <p className="leading-relaxed">
            Access Token được lưu hoàn toàn trong bộ nhớ RAM (không lưu <code className="font-mono text-ink">localStorage</code>). Khi thu hồi phiên, thiết bị tương ứng sẽ bị đăng xuất ngay ở yêu cầu API kế tiếp.
          </p>
        </div>
      </div>

      <ConfirmDialog
        isOpen={Boolean(confirmRevokeSession)}
        onClose={() => setConfirmRevokeSession(null)}
        onConfirm={handleRevokeOne}
        isLoading={Boolean(revokingId)}
        variant="danger"
        title="Thu hồi phiên đăng nhập thiết bị này?"
        description={`Thiết bị "${confirmRevokeSession?.deviceLabel || ''}" sẽ bị đăng xuất lập tức và phải nhập lại mật khẩu.`}
        confirmLabel="Thu hồi ngay"
      />

      <ConfirmDialog
        isOpen={confirmRevokeAll}
        onClose={() => setConfirmRevokeAll(false)}
        onConfirm={handleRevokeOthers}
        isLoading={revokingId === 'ALL'}
        variant="danger"
        title="Đăng xuất tất cả thiết bị khác?"
        description="Mọi phiên đăng nhập trên các máy tính và điện thoại khác sẽ bị vô hiệu hóa ngay lập tức."
        confirmLabel="Đăng xuất tất cả"
      />
    </main>
  );
};
