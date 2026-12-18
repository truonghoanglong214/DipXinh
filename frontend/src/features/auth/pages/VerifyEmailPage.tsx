import { useEffect, useRef, useState, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, Loader2, Mail, ShieldAlert } from 'lucide-react';
import { ApiClientError, authApi } from '@/domains/auth';
import { Button, FormField, Input } from '@/shared/ui';

function sanitizeInternalRedirect(raw: string | null): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!trimmed.startsWith('/') || trimmed.startsWith('//')) return null;
  return trimmed;
}

export function VerifyEmailPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token')?.trim() || '';
  const initialEmail = searchParams.get('email')?.trim() || '';
  const redirectTarget = sanitizeInternalRedirect(searchParams.get('redirect'));
  const loginLink = redirectTarget
    ? `/login?redirect=${encodeURIComponent(redirectTarget)}`
    : '/login';

  const [status, setStatus] = useState<'idle' | 'verifying' | 'success' | 'error'>(
    token ? 'verifying' : 'idle'
  );
  const [errorMessage, setErrorMessage] = useState('');
  const [email, setEmail] = useState(initialEmail);
  const [resending, setResending] = useState(false);
  const [resendMessage, setResendMessage] = useState('');
  const [resendError, setResendError] = useState('');
  const verifiedOnceRef = useRef(false);

  useEffect(() => {
    if (!token || verifiedOnceRef.current) return;
    verifiedOnceRef.current = true;

    setStatus('verifying');
    authApi
      .verifyEmail(token)
      .then(() => {
        setStatus('success');
      })
      .catch((err) => {
        setStatus('error');
        setErrorMessage(
          err instanceof ApiClientError || err instanceof Error
            ? err.message
            : 'Liên kết xác thực không hợp lệ hoặc đã hết hạn.'
        );
      });
  }, [token]);

  async function handleResend(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    setResendMessage('');
    setResendError('');
    const trimmed = email.trim().toLowerCase();
    if (!trimmed) {
      setResendError('Vui lòng nhập email đã đăng ký.');
      return;
    }

    setResending(true);
    try {
      await authApi.resendVerification(trimmed);
      setResendMessage('Nếu email tồn tại và chưa xác thực, liên kết kích hoạt mới đã được gửi.');
    } catch (err) {
      setResendError(
        err instanceof ApiClientError || err instanceof Error
          ? err.message
          : 'Không thể gửi lại email lúc này.'
      );
    } finally {
      setResending(false);
    }
  }

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-md">
        <Link
          to={loginLink}
          className="mb-6 inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          Quay lại đăng nhập
        </Link>

        <div className="rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover space-y-6">
          <div className="space-y-1.5">
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
              Xác thực tài khoản
            </p>
            <h1 className="text-2xl font-semibold text-ink tracking-tight">
              Kích hoạt email DịpXinh
            </h1>
          </div>

          {status === 'verifying' && (
            <div className="py-6 flex flex-col items-center text-center gap-3">
              <Loader2 className="w-8 h-8 animate-spin text-primary" />
              <p className="text-xs text-ink-muted">Đang xác thực liên kết kích hoạt của bạn...</p>
            </div>
          )}

          {status === 'success' && (
            <div className="text-center space-y-4 py-2">
              <div className="w-12 h-12 rounded-full bg-status-success-soft border border-status-success-border text-status-success mx-auto flex items-center justify-center">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div className="space-y-1">
                <h2 className="font-semibold text-ink text-sm">Email đã được xác thực</h2>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Tài khoản của bạn đã sẵn sàng. Bạn có thể đăng nhập để tiếp tục sử dụng DịpXinh.
                </p>
              </div>
              <Link to={loginLink} className="block pt-1">
                <Button variant="primary" size="lg" className="w-full">
                  Đăng nhập ngay
                </Button>
              </Link>
            </div>
          )}

          {(status === 'error' || status === 'idle') && (
            <div className="space-y-5">
              {status === 'error' && (
                <div className="p-3.5 rounded-xl bg-status-danger-soft border border-status-danger-border text-status-danger-text text-xs flex items-start gap-2.5">
                  <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
                  <span>{errorMessage}</span>
                </div>
              )}

              <p className="text-xs text-ink-muted leading-relaxed">
                Nhập email tài khoản để nhận lại liên kết xác thực mới (hiệu lực 24 giờ).
              </p>

              <form onSubmit={handleResend} className="space-y-4">
                <FormField label="Email tài khoản" required>
                  <Input
                    id="verify-resend-email"
                    type="email"
                    required
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                    placeholder="owner@boutique.vn"
                    leftIcon={<Mail className="w-4 h-4" />}
                  />
                </FormField>

                {resendError && (
                  <p className="text-xs text-status-danger-text">{resendError}</p>
                )}
                {resendMessage && (
                  <p className="text-xs text-status-success-text">{resendMessage}</p>
                )}

                <Button type="submit" variant="primary" size="lg" isLoading={resending} className="w-full">
                  Gửi lại email xác thực
                </Button>
              </form>
            </div>
          )}
        </div>
      </div>
    </main>
  );
}
