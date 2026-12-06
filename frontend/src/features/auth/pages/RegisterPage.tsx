import { useState, type FormEvent } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import {
  ArrowLeft,
  ArrowRight,
  CheckCircle2,
  LockKeyhole,
  Mail,
  Phone,
  Store,
  User,
} from 'lucide-react';
import { authApi, useAuth } from '@/domains/auth';
import { shopApi } from '@/domains/tenant';
import { ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import { Button, FormField, Input } from '@/shared/ui';

function toSlug(raw: string): string {
  return raw
    .toLowerCase()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[đĐ]/g, 'd')
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
}

export function RegisterPage() {
  const navigate = useNavigate();
  const { login, switchShop, refreshShops } = useAuth();

  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [shopName, setShopName] = useState('');
  const [phone, setPhone] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [successMsg, setSuccessMsg] = useState('');

  const slug = toSlug(shopName);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setError('');
    setSuccessMsg('');

    const trimmedEmail = email.trim().toLowerCase();
    const trimmedName = fullName.trim();
    const trimmedShopName = shopName.trim();

    if (!trimmedName || !trimmedEmail || !password || !trimmedShopName) {
      setError('Vui lòng điền đầy đủ các thông tin bắt buộc.');
      return;
    }

    if (password.length < 8) {
      setError('Mật khẩu cần tối thiểu 8 ký tự để bảo vệ tài khoản cửa hàng.');
      return;
    }

    if (!slug) {
      setError('Tên cửa hàng cần có ít nhất 1 chữ cái hoặc chữ số hợp lệ để tạo đường dẫn.');
      return;
    }

    setLoading(true);

    try {
      // 1. Register user account (fallback gracefully if offline in dev)
      let offlineMode = false;
      try {
        await authApi.register({
          email: trimmedEmail,
          password,
          displayName: trimmedName,
        });
        await login(trimmedEmail, password);
      } catch (err) {
        if (err instanceof ApiClientError && err.isNetworkError) {
          offlineMode = true;
        } else {
          throw err;
        }
      }

      // 2. Create first shop immediately so the owner never lands on an empty dashboard
      let targetSlug = slug;
      if (!offlineMode) {
        try {
          const created = await shopApi.createShop({ name: trimmedShopName, slug });
          demoStore.syncBackendShops([created]);
          targetSlug = created.slug;
          await refreshShops().catch(() => {});
          switchShop(targetSlug);
        } catch {
          // If shop slug already exists or fails, send user to ShopSelectorPage to pick/create cleanly
          setSuccessMsg('Tài khoản đã được tạo! Chuyển sang bước khởi tạo cửa hàng...');
          window.setTimeout(() => navigate('/dashboard/select-shop', { replace: true }), 500);
          return;
        }
      } else {
        const localShop = demoStore.createShop({
          name: trimmedShopName,
          slug,
          phone: phone.trim() || '0901 000 000',
          address: 'TP. Hồ Chí Minh, Việt Nam',
          description: 'Cửa hàng bán và cho thuê trang phục trên nền tảng DịpXinh.',
          accentColor: '#713F4B',
          plan: 'TRIAL',
          bannerUrl: '/images/demo/hero-fashion-rental.jpg',
        });
        targetSlug = localShop.slug;
      }

      setSuccessMsg('Khởi tạo tài khoản & cửa hàng Trial 14 ngày thành công!');
      window.setTimeout(() => {
        navigate(`/dashboard/${targetSlug}`, { replace: true });
      }, 500);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Không thể hoàn tất đăng ký lúc này.');
    } finally {
      setLoading(false);
    }
  }

  return (
    <main className="min-h-screen bg-canvas text-ink font-sans flex items-center justify-center px-4 py-10 sm:px-6">
      <div className="w-full max-w-lg">
        <Link
          to="/login"
          className="mb-6 inline-flex items-center gap-1.5 text-xs font-medium text-ink-muted hover:text-ink transition-colors"
        >
          <ArrowLeft className="w-3.5 h-3.5" />
          Đã có tài khoản? Quay lại đăng nhập
        </Link>

        <div className="rounded-2xl border border-border-default bg-surface p-7 sm:p-9 shadow-popover">
          <div className="mb-6 space-y-1.5">
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-primary">
              Dùng thử miễn phí 14 ngày
            </p>
            <h1 className="text-2xl font-semibold text-ink tracking-tight">
              Khởi tạo cửa hàng DịpXinh
            </h1>
            <p className="text-xs text-ink-muted leading-relaxed">
              Tạo tài khoản chủ cửa hàng và không gian quản lý kho QR đầu tiên chỉ trong 1 bước.
            </p>
          </div>

          <form onSubmit={handleSubmit} className="space-y-4">
            <FormField label="Họ và tên chủ cửa hàng" required>
              <Input
                value={fullName}
                onChange={(e) => setFullName(e.target.value)}
                placeholder="VD: Lê Thu Thảo"
                leftIcon={<User className="w-4 h-4" />}
                required
              />
            </FormField>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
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
                  required
                />
              </FormField>
            </div>

            <div className="pt-3 border-t border-border-subtle space-y-4">
              <FormField
                label="Tên cửa hàng / Showroom"
                required
                helperText={
                  slug ? `Đường dẫn Storefront dự kiến: /shop/${slug}` : 'Tự động sinh đường dẫn công khai'
                }
              >
                <Input
                  value={shopName}
                  onChange={(e) => setShopName(e.target.value)}
                  placeholder="VD: Áo Dài & Dạ Hội Lụa Vàng"
                  leftIcon={<Store className="w-4 h-4" />}
                  required
                />
              </FormField>

              <FormField label="Số điện thoại liên hệ">
                <Input
                  type="tel"
                  value={phone}
                  onChange={(e) => setPhone(e.target.value)}
                  placeholder="0901 234 567"
                  leftIcon={<Phone className="w-4 h-4" />}
                />
              </FormField>
            </div>

            {error && (
              <div
                role="alert"
                className="rounded-lg bg-status-danger-soft border border-status-danger-border px-3 py-2.5 text-xs text-status-danger-text"
              >
                {error}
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
              className="w-full"
            >
              Hoàn tất &amp; Mở Dashboard
            </Button>
          </form>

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
