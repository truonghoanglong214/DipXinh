import { useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  LockKeyhole,
  Mail,
  User,
} from 'lucide-react';
import { ApiClientError, authApi } from '@/domains/auth';
import { Button, FormField, Input } from '@/shared/ui';

function sanitizeInternalRedirect(raw: string | null): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return null;
  return trimmed;
}

export function RegisterPage() {
  const [searchParams] = useSearchParams();
  const explicitRedirect = sanitizeInternalRedirect(searchParams.get('redirect'));
  const postVerifyRedirect = explicitRedirect ?? '/dashboard/select-shop';
  const loginLink = `/login?redirect=${encodeURIComponent(postVerifyRedirect)}`;

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [resending, setResending] = useState(false);
  const [error, setError] = useState('');
  const [registeredEmail, setRegisteredEmail] = useState('');
  const [resendInfo, setResendInfo] = useState('');

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setResendInfo('');

    const trimmedEmail = email.trim().toLowerCase();
    const trimmedName = fullName.trim();

    if (!trimmedName || !trimmedEmail || !password) {
      setError('Vui lòng điền đầy đủ các thông tin bắt buộc.');
      return;
    }

    if (password.length < 8) {
      setError('Mật khẩu cần tối thiểu 8 ký tự để bảo vệ tài khoản.');
      return;
    }

    setLoading(true);
    try {
      await authApi.register({
        email: trimmedEmail,
        password,
        displayName: trimmedName,
        redirect: postVerifyRedirect,
      });
      setRegisteredEmail(trimmedEmail);
    } catch (err) {
      setError(
        err instanceof ApiClientError || err instanceof Error
          ? err.message
          : 'Không thể hoàn tất đăng ký lúc này.'
      );
    } finally {
      setLoading(false);
    }
  }

  async function handleResend() {
    if (!registeredEmail) return;
    setResending(true);
    setResendInfo('');
    try {
      await authApi.resendVerification(registeredEmail);
      setResendInfo('Đã gửi lại email kích hoạt. Vui lòng kiểm tra hộp thư đến hoặc thư rác.');
    } catch (err) {
      setResendInfo(err instanceof Error ? err.message : 'Không thể gửi lại email lúc này.');
    } finally {
      setResending(false);
    }
  }

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-lg">
        <Link
          to={loginLink}
          className="mb-6 inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          Đã có tài khoản? Quay lại đăng nhập
        </Link>

        <div className="rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover">
          <div className="mb-6 space-y-1.5">
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
              Dùng thử miễn phí 30 ngày
            </p>
            <h1 className="text-2xl font-semibold text-ink tracking-tight">
              Đăng ký tài khoản DịpXinh
            </h1>
            <p className="text-xs text-ink-muted leading-relaxed">
              Tạo tài khoản và xác thực email để khởi tạo không gian quản lý cửa hàng cho thuê &amp; bán trang phục.
            </p>
          </div>

          {registeredEmail ? (
            <div className="text-center space-y-4 py-3">
              <div className="w-12 h-12 rounded-full bg-status-success-soft border border-status-success-border text-status-success mx-auto flex items-center justify-center">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div className="space-y-1.5">
                <h2 className="font-semibold text-ink text-sm">Kiểm tra email để kích hoạt tài khoản</h2>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Chúng tôi đã gửi liên kết xác thực đến{' '}
                  <strong className="text-ink">{registeredEmail}</strong>. Vui lòng nhấn vào liên kết trong email trước khi đăng nhập.
                </p>
              </div>
              {resendInfo && <p className="text-xs text-primary">{resendInfo}</p>}
              <div className="flex flex-col sm:flex-row gap-2.5 pt-2">
                <Button
                  type="button"
                  variant="outline"
                  className="flex-1"
                  isLoading={resending}
                  onClick={handleResend}
                >
                  Gửi lại email kích hoạt
                </Button>
                <Link to={loginLink} className="flex-1">
                  <Button variant="primary" className="w-full">
                    Tới trang đăng nhập
                  </Button>
                </Link>
              </div>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-4">
              <FormField label="Họ và tên" required>
                <Input
                  value={fullName}
                  onChange={(e) => setFullName(e.target.value)}
                  placeholder="VD: Lê Thu Thảo"
                  leftIcon={<User className="w-4 h-4" />}
                  required
                />
              </FormField>

              <FormField label="Email đăng nhập" required>
                <Input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="thuthao@atelier.vn"
                  leftIcon={<Mail className="w-4 h-4" />}
                  required
                />
              </FormField>

              <FormField label="Mật khẩu" required helperText="Tối thiểu 8 ký tự">
                <Input
                  type="password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  placeholder="••••••••"
                  leftIcon={<LockKeyhole className="w-4 h-4" />}
                  minLength={8}
                  required
                />
              </FormField>

              {error && (
                <div
                  role="alert"
                  className="rounded-lg bg-status-danger-soft border border-status-danger-border px-3 py-2.5 text-xs text-status-danger-text"
                >
                  {error}
                </div>
              )}

              <Button
                type="submit"
                variant="primary"
                size="lg"
                isLoading={loading}
                rightIcon={<ArrowRight className="w-4 h-4" />}
                className="w-full"
              >
                Đăng ký &amp; Gửi email kích hoạt
              </Button>
            </form>
          )}

          <p className="mt-5 text-center text-xs text-ink-muted">
            Đã có tài khoản?{' '}
            <Link to="/login" className="font-semibold text-primary hover:underline">
              Đăng nhập ngay
            </Link>
          </p>
        </div>
      </div>
    </main>
  );
}
