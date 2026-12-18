import { useState, type FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, ArrowRight, CheckCircle2, Mail } from 'lucide-react';
import { authApi } from '@/domains/auth';
import { Button, FormField, Input } from '@/shared/ui';

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('');
  const [loading, setLoading] = useState(false);
  const [submitted, setSubmitted] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    const trimmed = email.trim().toLowerCase();
    if (!trimmed) return;

    setLoading(true);
    try {
      await authApi.requestPasswordReset(trimmed);
      setSubmitted(true);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể gửi yêu cầu khôi phục lúc này.');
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
              Khôi phục tài khoản
            </p>
            <h1 className="text-2xl font-semibold text-ink tracking-tight">
              Đặt lại mật khẩu
            </h1>
            <p className="text-xs text-ink-muted leading-relaxed">
              Nhập email tài khoản của bạn để nhận liên kết đặt lại mật khẩu bảo mật.
            </p>
          </div>

          {submitted ? (
            <div className="text-center space-y-4 py-3">
              <div className="w-12 h-12 rounded-full bg-status-success-soft border border-status-success-border text-status-success mx-auto flex items-center justify-center">
                <CheckCircle2 className="w-6 h-6" />
              </div>
              <div className="space-y-1">
                <h2 className="font-semibold text-ink text-sm">Đã gửi email khôi phục</h2>
                <p className="text-xs text-ink-muted leading-relaxed">
                  Nếu email <strong className="text-ink">{email}</strong> tồn tại trên hệ thống, bạn sẽ nhận được liên kết đặt lại mật khẩu qua email trong ít phút.
                </p>
              </div>
              <Link to="/login" className="inline-block pt-2">
                <Button variant="outline" size="sm">
                  Trở lại màn hình đăng nhập
                </Button>
              </Link>
            </div>
          ) : (
            <form onSubmit={handleSubmit} className="space-y-4">
              <FormField label="Email đăng ký" required>
                <Input
                  type="email"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="name@dipxinh.vn"
                  leftIcon={<Mail className="w-4 h-4" />}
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
                Gửi liên kết khôi phục
              </Button>
            </form>
          )}
        </div>
      </div>
    </main>
  );
}
