import React from 'react';
import { useNavigate } from 'react-router-dom';
import { Button, Badge } from '@/shared/ui';
import { ShieldAlert, ArrowLeft, Home, Lock } from 'lucide-react';
import { useAuth } from '@/domains/auth';

export interface AccessDeniedPageProps {
  requiredRole?: string;
  currentRole?: string;
}

export const AccessDeniedPage: React.FC<AccessDeniedPageProps> = ({
  requiredRole = 'PLATFORM_ADMIN',
  currentRole,
}) => {
  const navigate = useNavigate();
  const { user, shops } = useAuth();
  const resolvedRole = currentRole || user?.role || 'GUEST';
  const fallbackSlug = user?.currentShopSlug || shops[0]?.slug;

  return (
    <div className="min-h-screen bg-canvas flex items-center justify-center p-4">
      <div className="w-full max-w-lg bg-surface rounded-2xl border border-status-danger-border shadow-popover p-6 sm:p-8 text-center space-y-6">
        <div className="w-16 h-16 rounded-2xl bg-status-danger-soft border border-status-danger-border text-status-danger mx-auto flex items-center justify-center shadow-card">
          <ShieldAlert className="w-8 h-8 stroke-[1.5]" />
        </div>

        <div className="space-y-2">
          <div className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-status-danger-soft border border-status-danger-border text-xs font-semibold text-status-danger-text">
            <Lock className="w-3.5 h-3.5" />
            Lỗi 403 · Quyền Truy Cập Bị Từ Chối
          </div>
          <h1 className="text-xl sm:text-2xl font-bold text-ink tracking-tight">
            Bạn không có quyền truy cập khu vực này
          </h1>
          <p className="text-xs sm:text-sm text-ink-muted leading-relaxed max-w-md mx-auto">
            Tài khoản hiện tại của bạn không có đặc quyền{' '}
            <code className="font-mono font-semibold text-ink">{requiredRole}</code> để truy cập trang này.
          </p>
        </div>

        <div className="p-4 rounded-xl border border-border-default bg-surface-subtle text-left space-y-2 text-xs">
          <div className="flex items-center justify-between">
            <span className="font-semibold text-ink">Vai trò hiện tại của bạn:</span>
            <Badge tone="warning" styleVariant="soft" withDot>
              {resolvedRole}
            </Badge>
          </div>
          <div className="flex items-center justify-between">
            <span className="font-semibold text-ink">Vai trò yêu cầu:</span>
            <Badge tone="danger" styleVariant="solid">
              {requiredRole}
            </Badge>
          </div>
        </div>

        <div className="flex flex-col sm:flex-row items-center justify-center gap-3 pt-2">
          <Button
            variant="outline"
            leftIcon={<ArrowLeft className="w-4 h-4" />}
            onClick={() => navigate(fallbackSlug ? `/dashboard/${fallbackSlug}` : '/dashboard/select-shop')}
          >
            Về Dashboard Cửa Hàng
          </Button>
          <Button
            variant="primary"
            leftIcon={<Home className="w-4 h-4" />}
            onClick={() => navigate('/')}
          >
            Về Trang Chủ
          </Button>
        </div>
      </div>
    </div>
  );
};
