import { SetMetadata } from '@nestjs/common';
import { Permission } from './permissions';

export const REQUIRED_PERMISSIONS_KEY = 'required_permissions';
export const RequirePermissions = (...permissions: Permission[]) =>
  SetMetadata(REQUIRED_PERMISSIONS_KEY, permissions);

/** Allow staff JWT without adminTotpEnabled (TOTP setup/confirm only). */
export const SKIP_ADMIN_TOTP_KEY = 'skip_admin_totp';
export const AllowAdminWithoutTotp = () => SetMetadata(SKIP_ADMIN_TOTP_KEY, true);
