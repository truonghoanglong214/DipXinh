import { useState, type FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  Eye,
  EyeOff,
  LockKeyhole,
  Mail,
  PackageCheck,
  ShieldCheck,
  Wallet,
} from 'lucide-react';
import { ApiClientError, authApi, useAuth } from '@/domains/auth';
import { Button, FormField, Input } from '@/shared/ui';

export function LoginPage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const { login } = useAuth();

  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [needsVerification, setNeedsVerification] = useState(false);
  const [resendingVerification, setResendingVerification] = useState(false);
  const [successMsg, setSuccessMsg] = useState('');

  const rawRedirect = searchParams.get('redirect')?.trim() || null;
  const redirectUrl =
    rawRedirect && rawRedirect.startsWith('/') && !rawRedirect.startsWith('//')
      ? rawRedirect
      : null;

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setNeedsVerification(false);
    setSuccessMsg('');

    if (!email.trim() || !password) {
      setError('Vui lòng nhập đầy đủ email và mật khẩu.');
      return;
    }

    setLoading(true);

    try {
      const user = await login(email, password);
      setSuccessMsg('Đăng nhập thành công! Đang mở không gian làm việc...');

      window.setTimeout(() => {
        if (redirectUrl) {
          navigate(redirectUrl, { replace: true });
        } else if (user.platformAdmin || user.role === 'ROLE_PLATFORM_ADMIN') {
          navigate('/platform', { replace: true });
        } else if (user.role === 'ROLE_CUSTOMER') {
          navigate(user.currentShopSlug ? `/shop/${user.currentShopSlug}` : '/account/orders', {
            replace: true,
          });
        } else {
          navigate(
            user.currentShopSlug ? `/dashboard/${user.currentShopSlug}` : '/dashboard/select-shop',
            { replace: true }
          );
        }
      }, 300);
    } catch (err) {
      if (err instanceof ApiClientError && err.error === 'EMAIL_NOT_VERIFIED') {
        setNeedsVerification(true);
      }
      setError(
        err instanceof Error
          ? err.message
          : 'Không thể đăng nhập. Vui lòng kiểm tra lại email hoặc mật khẩu.'
      );
    } finally {
      setLoading(false);
    }
  }

  async function handleResendVerification() {
    const trimmed = email.trim().toLowerCase();
    if (!trimmed) return;
    setResendingVerification(true);
    try {
      await authApi.resendVerification(trimmed);
      setSuccessMsg('Đã gửi lại email kích hoạt. Vui lòng kiểm tra hộp thư đến.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể gửi lại email kích hoạt.');
    } finally {
      setResendingVerification(false);
    }
  }

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-5xl grid grid-cols-1 lg:grid-cols-12 gap-8 items-center">
        {/* Left Operational Value Panel (Desktop) */}
        <section className="hidden lg:flex lg:col-span-6 flex-col justify-between pr-6 space-y-8">
          <div className="space-y-4">
            <Link
              to="/"
              className="inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5" />
              Quay về trang chủ DịpXinh
            </Link>

            <div className="flex items-center gap-3 pt-2">
              <img
                src="/brand/dipxinh-mark.png"
                alt="DịpXinh"
                className="w-10 h-10 object-contain"
              />
              <div>
                <span className="block font-display text-2xl italic font-medium leading-none text-ink">
                  DịpXinh
                </span>
                <span className="block text-[10px] font-semibold uppercase tracking-[0.18em] text-accent mt-1">
                  Atelier Operations SaaS
                </span>
              </div>
            </div>

            <h1 className="text-3xl font-semibold tracking-tight text-ink leading-snug pt-2">
              Vận hành tiệm bán &amp; cho thuê trang phục gọn gàng trên một nền tảng.
            </h1>
            <p className="text-sm text-ink-muted leading-relaxed">
              Kiểm soát lịch từng chiếc trang phục, đối soát chuyển khoản giữ chỗ 2 chặng và khóa an toàn sổ cái tiền cọc theo thời gian thực.
            </p>
          </div>

          <ul className="space-y-3.5 text-xs text-ink-muted">
            <li className="flex items-start gap-3 p-3.5 rounded-xl bg-surface border border-border-default shadow-card">
              <div className="w-8 h-8 rounded-lg bg-primary-soft text-primary flex items-center justify-center shrink-0">
                <PackageCheck className="w-4 h-4" />
              </div>
              <div>
                <strong className="text-ink font-semibold block">Quản lý tồn kho theo size &amp; ngày</strong>
                Chống trùng lịch tuyệt đối với bộ đệm giặt hấp và sửa số đo trước ngày nhận.
              </div>
            </li>
            <li className="flex items-start gap-3 p-3.5 rounded-xl bg-surface border border-border-default shadow-card">
              <div className="w-8 h-8 rounded-lg bg-primary-soft text-primary flex items-center justify-center shrink-0">
                <Wallet className="w-4 h-4" />
              </div>
              <div>
                <strong className="text-ink font-semibold block">Tách bạch Doanh thu &amp; Quỹ tiền cọc</strong>
                Công thức khả hoàn tự động trừ sự cố đang mở, chống hoàn nhầm tiền cọc.
              </div>
            </li>
            <li className="flex items-start gap-3 p-3.5 rounded-xl bg-surface border border-border-default shadow-card">
              <div className="w-8 h-8 rounded-lg bg-primary-soft text-primary flex items-center justify-center shrink-0">
                <ShieldCheck className="w-4 h-4" />
              </div>
              <div>
                <strong className="text-ink font-semibold block">Phân quyền chuẩn theo vai trò</strong>
                Tách rõ đặc quyền Chủ cửa hàng, Quản lý, Nhân viên quầy và Quản trị nền tảng.
              </div>
            </li>
          </ul>
        </section>

        {/* Right Focused Login Card */}
        <section className="lg:col-span-6 w-full max-w-md mx-auto">
          <Link
            to="/"
            className="lg:hidden mb-5 inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            Quay về trang chủ
          </Link>

          <div className="rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover">
            <div className="mb-6 space-y-1.5">
              <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
                Đăng nhập hệ thống
              </p>
              <h2 className="text-2xl font-semibold text-ink tracking-tight">
                Chào mừng trở lại
              </h2>
              <p className="text-xs text-ink-muted leading-relaxed">
                Nhập tài khoản nhân sự hoặc khách hàng DịpXinh để tiếp tục.
              </p>
            </div>

            <form onSubmit={handleSubmit} className="space-y-4">
              <FormField label="Email đăng nhập" required>
                <Input
                  id="login-email"
                  type="email"
                  autoComplete="username"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  placeholder="name@dipxinh.vn"
                  leftIcon={<Mail className="w-4 h-4" />}
                  required
                />
              </FormField>

              <div className="space-y-1.5">
                <div className="flex items-center justify-between">
                  <label htmlFor="login-password" className="text-xs font-semibold text-ink">
                    Mật khẩu <span className="text-status-danger">*</span>
                  </label>
                  <Link
                    to="/forgot-password"
                    className="text-xs font-medium text-primary hover:underline"
                  >
                    Quên mật khẩu?
                  </Link>
                </div>
                <div className="relative">
                  <Input
                    id="login-password"
                    type={showPassword ? 'text' : 'password'}
                    autoComplete="current-password"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                    placeholder="Nhập mật khẩu"
                    leftIcon={<LockKeyhole className="w-4 h-4" />}
                    className="pr-10"
                    required
                  />
                  <button
                    type="button"
                    onClick={() => setShowPassword((prev) => !prev)}
                    aria-label={showPassword ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
                    className="absolute right-2.5 top-1/2 -translate-y-1/2 p-1 text-ink-muted hover:text-ink rounded cursor-pointer"
                  >
                    {showPassword ? <EyeOff className="w-4 h-4" /> : <Eye className="w-4 h-4" />}
                  </button>
                </div>
              </div>

              {error && (
                <div
                  role="alert"
                  className="rounded-lg bg-status-danger-soft border border-status-danger-border px-3 py-2.5 text-xs text-status-danger-text space-y-2"
                >
                  <p>{error}</p>
                  {needsVerification && (
                    <div className="flex flex-wrap items-center gap-2 pt-1">
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        isLoading={resendingVerification}
                        onClick={handleResendVerification}
                      >
                        Gửi lại email kích hoạt
                      </Button>
                      <Link
                        to={`/verify-email?email=${encodeURIComponent(email.trim().toLowerCase())}`}
                        className="font-semibold underline"
                      >
                        Mở trang xác thực
                      </Link>
                    </div>
                  )}
                </div>
              )}

              {successMsg && (
                <div
                  role="status"
                  className="rounded-lg bg-status-success-soft border border-status-success-border px-3 py-2.5 text-xs text-status-success-text flex items-center gap-2"
                >
                  <CheckCircle2 className="w-4 h-4 shrink-0 text-status-success" />
                  <span>{successMsg}</span>
                </div>
              )}

              <Button
                type="submit"
                variant="primary"
                size="lg"
                isLoading={loading}
                rightIcon={<ArrowRight className="w-4 h-4" />}
                className="w-full mt-1"
              >
                Đăng nhập
              </Button>
            </form>

            <p className="mt-6 text-center text-xs text-ink-muted">
              Chưa có tài khoản cửa hàng?{' '}
              <Link
                to={
                  redirectUrl
                    ? `/register?redirect=${encodeURIComponent(redirectUrl)}`
                    : '/register'
                }
                className="font-semibold text-primary hover:underline"
              >
                Đăng ký dùng thử 30 ngày
              </Link>
            </p>
          </div>
        </section>
      </div>
    </main>
  );
}
