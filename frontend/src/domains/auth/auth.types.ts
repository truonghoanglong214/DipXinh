import type { UserRole as DomainRole } from '@/shared/model/domain';

export type UserRole =
  | 'ROLE_PLATFORM_ADMIN'
  | 'ROLE_SHOP_OWNER'
  | 'ROLE_SHOP_MANAGER'
  | 'ROLE_SHOP_STAFF'
  | 'ROLE_CUSTOMER';

export interface AuthUser {
  id: string;
  email: string;
  displayName: string;
  role: UserRole;
  shopIds: string[];
  currentShopSlug: string;
}

export interface LoginRequestDto {
  email: string;
  password: string;
}

export interface LoginResponseDto {
  accessToken: string;
  user: {
    id: string;
    email: string;
    displayName: string;
    role?: UserRole;
  };
}

export interface RegisterRequestDto {
  email: string;
  password: string;
  displayName: string;
}

export interface AuthSessionItem {
  id: string;
  deviceLabel: string;
  ipAddress?: string;
  userAgent?: string;
  createdAt: string;
  lastUsedAt: string;
  expiresAt: string;
  isCurrent: boolean;
}

export interface ChangePasswordRequestDto {
  currentPassword: string;
  newPassword: string;
}

export interface AuthState {
  user: AuthUser | null;
  isAuthenticated: boolean;
  isLoading: boolean;
}

export function mapAuthRoleToDomainRole(role: UserRole): DomainRole {
  switch (role) {
    case 'ROLE_PLATFORM_ADMIN':
      return 'PLATFORM_ADMIN';
    case 'ROLE_SHOP_MANAGER':
      return 'SHOP_MANAGER';
    case 'ROLE_SHOP_STAFF':
      return 'SHOP_STAFF';
    case 'ROLE_CUSTOMER':
      return 'CUSTOMER';
    case 'ROLE_SHOP_OWNER':
    default:
      return 'SHOP_OWNER';
  }
}

export function mapDomainRoleToAuthRole(role: DomainRole): UserRole {
  switch (role) {
    case 'PLATFORM_ADMIN':
      return 'ROLE_PLATFORM_ADMIN';
    case 'SHOP_MANAGER':
      return 'ROLE_SHOP_MANAGER';
    case 'SHOP_STAFF':
      return 'ROLE_SHOP_STAFF';
    case 'CUSTOMER':
      return 'ROLE_CUSTOMER';
    case 'SHOP_OWNER':
    default:
      return 'ROLE_SHOP_OWNER';
  }
}

export function inferRoleFromEmail(email: string): UserRole {
  const lower = email.toLowerCase();
  if (lower.includes('admin')) return 'ROLE_PLATFORM_ADMIN';
  if (lower.includes('manager')) return 'ROLE_SHOP_MANAGER';
  if (lower.includes('staff')) return 'ROLE_SHOP_STAFF';
  if (lower.includes('customer') || lower.includes('khach')) return 'ROLE_CUSTOMER';
  return 'ROLE_SHOP_OWNER';
}
