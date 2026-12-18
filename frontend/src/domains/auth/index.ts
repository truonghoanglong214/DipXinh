export { AuthProvider, useAuth, type AuthContextValue } from './AuthContext';
export { authApi } from './auth.api';
export { ApiClientError } from '@/shared/http';
export {
  mapAuthRoleToDomainRole,
  mapDomainRoleToAuthRole,
  type AuthSessionItem,
  type AuthState,
  type AuthUser,
  type ChangePasswordRequestDto,
  type DomainRole,
  type LoginRequestDto,
  type LoginResponseDto,
  type RegisterRequestDto,
  type UserRole,
} from './auth.types';
