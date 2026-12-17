import { ForbiddenException } from '@nestjs/common';
import { Reflector } from '@nestjs/core';
import { PermissionsGuard } from './permissions.guard';
import { Permission } from './permissions';
import {
  REQUIRED_PERMISSIONS_KEY,
  SKIP_ADMIN_TOTP_KEY,
} from './permissions.decorator';
import { AdminRole } from './admin-roles';

describe('PermissionsGuard admin TOTP', () => {
  const reflector = {
    getAllAndOverride: jest.fn(),
  } as unknown as Reflector;
  const guard = new PermissionsGuard(reflector);

  function ctx(user: { role?: string; adminTotpEnabled?: boolean }) {
    return {
      getHandler: () => ({}),
      getClass: () => ({}),
      switchToHttp: () => ({
        getRequest: () => ({ user }),
      }),
    } as never;
  }

  beforeEach(() => {
    jest.mocked(reflector.getAllAndOverride).mockReset();
  });

  it('blocks privileged admin actions without TOTP enrolled', () => {
    jest.mocked(reflector.getAllAndOverride).mockImplementation((key) => {
      if (key === REQUIRED_PERMISSIONS_KEY) {
        return [Permission.VIEW_ADMIN_DASHBOARD];
      }
      if (key === SKIP_ADMIN_TOTP_KEY) return false;
      return undefined;
    });
    expect(() =>
      guard.canActivate(
        ctx({ role: AdminRole.SUPER_ADMIN, adminTotpEnabled: false }),
      ),
    ).toThrow(ForbiddenException);
  });

  it('allows privileged admin actions when TOTP enrolled', () => {
    jest.mocked(reflector.getAllAndOverride).mockImplementation((key) => {
      if (key === REQUIRED_PERMISSIONS_KEY) {
        return [Permission.VIEW_ADMIN_DASHBOARD];
      }
      if (key === SKIP_ADMIN_TOTP_KEY) return false;
      return undefined;
    });
    expect(
      guard.canActivate(
        ctx({ role: AdminRole.SUPER_ADMIN, adminTotpEnabled: true }),
      ),
    ).toBe(true);
  });

  it('allows TOTP setup path without enrollment via AllowAdminWithoutTotp', () => {
    jest.mocked(reflector.getAllAndOverride).mockImplementation((key) => {
      if (key === REQUIRED_PERMISSIONS_KEY) {
        return [Permission.VIEW_ADMIN_DASHBOARD];
      }
      if (key === SKIP_ADMIN_TOTP_KEY) return true;
      return undefined;
    });
    expect(
      guard.canActivate(
        ctx({ role: AdminRole.SUPER_ADMIN, adminTotpEnabled: false }),
      ),
    ).toBe(true);
  });
});
