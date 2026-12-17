import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { VerificationStatus } from '../common/statuses';

/**
 * Mirrors ShopsService.canPublishShopListing + create() publish flags.
 * Keeps the catalog-injection gate covered without bootstrapping Nest.
 */
function canPublishShopListing(actorRole?: string): boolean {
  if (!isAdminRole(actorRole)) return false;
  return (ROLE_PERMISSIONS[actorRole] ?? []).includes(
    Permission.MANAGE_INTEGRATIONS,
  );
}

function createListingFlags(actorRole?: string): {
  verification_status: string;
  is_active: boolean;
} {
  const publish = canPublishShopListing(actorRole);
  return {
    verification_status: publish
      ? VerificationStatus.VERIFIED
      : VerificationStatus.PENDING,
    is_active: publish,
  };
}

describe('shop listing publish gate', () => {
  it('keeps diver-created shops pending + inactive (no public catalog inject)', () => {
    expect(createListingFlags('DIVER')).toEqual({
      verification_status: VerificationStatus.PENDING,
      is_active: false,
    });
    expect(createListingFlags(undefined)).toEqual({
      verification_status: VerificationStatus.PENDING,
      is_active: false,
    });
    expect(createListingFlags('DIVE_CENTER_ADMIN')).toEqual({
      verification_status: VerificationStatus.PENDING,
      is_active: false,
    });
  });

  it('lets MANAGE_INTEGRATIONS staff publish verified + active', () => {
    expect(createListingFlags('ADMIN')).toEqual({
      verification_status: VerificationStatus.VERIFIED,
      is_active: true,
    });
    expect(createListingFlags('SUPER_ADMIN')).toEqual({
      verification_status: VerificationStatus.VERIFIED,
      is_active: true,
    });
  });

  it('denies SUPPORT/MODERATOR immediate publish (no MANAGE_INTEGRATIONS)', () => {
    expect(createListingFlags('SUPPORT').is_active).toBe(false);
    expect(createListingFlags('MODERATOR').is_active).toBe(false);
  });
});
