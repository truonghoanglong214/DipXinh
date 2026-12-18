import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, Lock, ShieldAlert } from 'lucide-react';
import { ApiClientError, authApi } from '@/domains/auth';
import { Button, FormField, Input } from '@/shared/ui';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token')?.trim() || '';

  const [newPassword, setNewPassword] = useState('');
  const [confirmPassword, setConfirmPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');

    if (!token) {
      setError('Liên kết đặt lại mật khẩu thiếu token hợp lệ.');
      return;
    }
    if (newPassword.length < 8) {
      setError('Mật khẩu mới phải có ít nhất 8 ký tự.');
      return;
    }
    if (newPassword !== confirmPassword) {
      setError('Xác nhận mật khẩu chưa khớp.');
      return;
    }

    setLoading(true);
    try {
      await authApi.resetPassword(token, newPassword);
      setSubmitted(true);
    } catch (err) {
      setError(
        err instanceof ApiClientError || err instanceof Error
          ? err.message
          : 'Không thể đặt lại mật khẩu. Liên kết có thể đã hết hạn.'
      );
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-md">
        <Link
          to="/login"
          className="mb-6 inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          Quay lại đăng nhập
        </Link>

        <div className="rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover">
          <div className="mb-6 space-y-1.5">
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
              Bảo mật tài khoản
            </p>
            <h1 className="text-2xl font-semibold text-ink tracking-tight">
              Thiết lập mật khẩu mới
            </h1>
            <p className="text-xs text-ink-muted leading-relaxed">
              Mật khẩu mới cần tối thiểu 8 ký tự. Sau khi đổi, mọi phiên đăng nhập cũ sẽ được thu hồi.
            </p>
          </div>

          {submitted ? (
            <div className="text-center space-y-4 py-3">
              <div className="w-12 h-12 rounded-full bg-status-success-soft border border-status-success-border text-status-success mx-auto flex items-center justify-center">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div className="space-y-1">
                <h2 className="font-semibold text-ink text-sm">Đã cập nhật mật khẩu</h2>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Bạn có thể đăng nhập ngay bằng mật khẩu mới.
                </p>
              </div>
              <Link to="/login" className="block pt-2">
                <Button variant="primary" size="lg" className="w-full">
                  Đăng nhập ngay
                </Button>
              </Link>
            </div>
          ) : !token ? (
            <div className="space-y-4">
              <div className="p-3.5 rounded-xl bg-status-danger-soft border border-status-danger-border text-status-danger-text text-xs flex items-start gap-2.5">
                <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
                <span>Liên kết đặt lại mật khẩu không hợp lệ hoặc thiếu token.</span>
              </div>
              <Link to="/forgot-password" className="block">
                <Button variant="primary" className="w-full">
                  Yêu cầu liên kết mới
                </Button>
              </Link>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-4">
              <FormField label="Mật khẩu mới" required>
                <Input
                  id="reset-new-password"
                  type="password"
                  required
                  minLength={8}
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.target.value)}
                  placeholder="Tối thiểu 8 ký tự"
                  leftIcon={<Lock className="w-4 h-4" />}
                />
              </FormField>

              <FormField label="Xác nhận mật khẩu mới" required>
                <Input
                  id="reset-confirm-password"
                  type="password"
                  required
                  minLength={8}
                  value={confirmPassword}
                  onChange={(e) => setConfirmPassword(e.target.value)}
                  placeholder="Nhập lại mật khẩu mới"
                  leftIcon={<Lock className="w-4 h-4" />}
                />
              </FormField>

              {error && (
                <div className="p-3 rounded-lg bg-status-danger-soft border border-status-danger-border text-xs text-status-danger-text">
                  {error}
                </div>
              )}

              <Button type="submit" variant="primary" size="lg" isLoading={loading} className="w-full">
                Lưu mật khẩu mới
              </Button>
            </form>
          )}
        </div>
      </div>
    </main>
  );
}
