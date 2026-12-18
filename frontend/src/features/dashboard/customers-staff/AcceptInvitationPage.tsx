import { useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { CheckCircle2, Loader2, LogIn, ShieldAlert, Store } from 'lucide-react';
import { useAuth } from '@/domains/auth';
import { ApiClientError, staffApi } from '@/domains/tenant';
import { Button } from '@/shared/ui';

export function AcceptInvitationPage() {
  const [searchParams] = useSearchParams();
  const location = useLocation();
  const navigate = useNavigate();
  const { isAuthenticated, isLoading: authLoading, refreshShops } = useAuth();

  const token = searchParams.get('token')?.trim() || '';
  const [status, setStatus] = useState<'idle' | 'accepting' | 'success' | 'error'>('idle');
  const [errorMessage, setErrorMessage] = useState('');
  const [acceptedShopName, setAcceptedShopName] = useState('');
  const acceptedOnceRef = useRef(false);

  const redirectTarget = encodeURIComponent(`${location.pathname}${location.search}`);

  useEffect(() => {
    if (authLoading || !isAuthenticated || !token || acceptedOnceRef.current) return;
    acceptedOnceRef.current = true;
    setStatus('accepting');

    staffApi
      .acceptInvitation(token)
      .then(async (res) => {
        setAcceptedShopName(res.shopName || res.shopSlug);
        await refreshShops();
        setStatus('success');
        window.setTimeout(() => {
          navigate(res.shopSlug ? `/dashboard/${res.shopSlug}` : '/dashboard/select-shop', {
            replace: true,
          });
        }, 1200);
      })
      .catch((err) => {
        setStatus('error');
        setErrorMessage(
          err instanceof ApiClientError || err instanceof Error
            ? err.message
            : 'Lời mời không hợp lệ, đã hết hạn hoặc không khớp tài khoản.'
        );
      });
  }, [authLoading, isAuthenticated, navigate, refreshShops, token]);

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-md rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover space-y-5 text-center">
        <div className="w-12 h-12 rounded-2xl bg-primary-soft border border-primary-border text-primary mx-auto flex items-center justify-center">
          <Store className="w-6 h-6" />
        </div>

        <div className="space-y-1.5">
          <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
            Lời mời nhân sự
          </p>
          <h1 className="text-xl font-semibold text-ink tracking-tight">
            Tham gia vận hành cửa hàng
          </h1>
        </div>

        {!token ? (
          <div className="space-y-4">
            <div className="p-3.5 rounded-xl bg-status-danger-soft border border-status-danger-border text-status-danger-text text-xs flex items-start gap-2.5 text-left">
              <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
              <span>Liên kết lời mời thiếu mã token hợp lệ.</span>
            </div>
            <Link to="/" className="block">
              <Button variant="outline" className="w-full">
                Về trang chủ
              </Button>
            </Link>
          </div>
        ) : authLoading || status === 'accepting' ? (
          <div className="py-4 flex flex-col items-center gap-3">
            <Loader2 className="w-7 h-7 animate-spin text-primary" />
            <p className="text-xs text-ink-muted">Đang xử lý lời mời tham gia cửa hàng...</p>
          </div>
        ) : !isAuthenticated ? (
          <div className="space-y-4">
            <p className="text-xs text-ink-muted leading-relaxed">
              Vui lòng đăng nhập bằng đúng email được mời để kích hoạt quyền nhân sự tại cửa hàng.
            </p>
            <div className="flex flex-col gap-2">
              <Link to={`/login?redirect=${redirectTarget}`}>
                <Button variant="primary" className="w-full" leftIcon={<LogIn className="w-4 h-4" />}>
                  Đăng nhập để chấp nhận lời mời
                </Button>
              </Link>
              <Link to={`/register?redirect=${redirectTarget}`}>
                <Button variant="outline" className="w-full">
                  Chưa có tài khoản? Đăng ký ngay
                </Button>
              </Link>
            </div>
          </div>
        ) : status === 'success' ? (
          <div className="space-y-3 py-2">
            <div className="w-11 h-11 rounded-full bg-status-success-soft border border-status-success-border text-status-success mx-auto flex items-center justify-center">
              <CheckCircle2 className="w-6 h-6" />
            </div>
            <p className="text-xs text-ink-muted">
              Đã tham gia <strong>{acceptedShopName}</strong> thành công. Đang chuyển vào Dashboard...
            </p>
          </div>
        ) : (
          <div className="space-y-4">
            <div className="p-3.5 rounded-xl bg-status-danger-soft border border-status-danger-border text-status-danger-text text-xs flex items-start gap-2.5 text-left">
              <ShieldAlert className="w-4 h-4 shrink-0 mt-0.5" />
              <span>{errorMessage}</span>
            </div>
            <Link to="/dashboard/select-shop" className="block">
              <Button variant="outline" className="w-full">
                Về danh sách cửa hàng
              </Button>
            </Link>
          </div>
        )}
      </div>
    </main>
  );
}
