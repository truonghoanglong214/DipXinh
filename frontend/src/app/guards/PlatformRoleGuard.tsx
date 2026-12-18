import React from 'react';
import { Outlet } from 'react-router-dom';
import { useAuth } from '@/domains/auth';
import { AccessDeniedPage } from '../pages/AccessDeniedPage';
import { LoadingState } from '@/shared/ui';

export interface PlatformRoleGuardProps {
  requiredRole?: string;
}

/**
 * PlatformRoleGuard
 *
 * Bảo vệ hiển thị (UI Visibility Boundary): Chỉ người dùng có vai trò ROLE_PLATFORM_ADMIN
 * mới được điều hướng vào cụm Platform Admin Console (/platform/*).
 */
export const PlatformRoleGuard: React.FC<PlatformRoleGuardProps> = ({
  requiredRole = 'ROLE_PLATFORM_ADMIN',
}) => {
  const { user, isLoading } = useAuth();

  if (isLoading) {
    return (
      <div className="min-h-screen bg-canvas flex items-center justify-center">
        <LoadingState message="Đang xác thực quyền quản trị nền tảng..." />
      </div>
    );
  }

  const currentRole = user?.role || 'GUEST';
  const normCurrent = currentRole.replace(/^ROLE_/, '');
  const normRequired = requiredRole.replace(/^ROLE_/, '');

  if (!user?.platformAdmin && normCurrent !== normRequired) {
    return <AccessDeniedPage requiredRole={requiredRole} currentRole={currentRole} />;
  }

  return <Outlet />;
};
