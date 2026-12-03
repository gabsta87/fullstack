import { canEditRights, canManageAccount, hasAdminRight } from './admin-rights';

describe('admin rights', () => {
  const moderator = { id: 'm', role: 'ADMIN', rights: ['MODERATION'] };
  const staff = { id: 's', role: 'ADMIN', rights: ['STAFF'] };
  const noRight = { id: 'n', role: 'ADMIN', rights: [] };
  const superAdmin = { id: 'root', role: 'SUPER_ADMIN', rights: null };
  const otherAdmin = { id: 'a2', role: 'ADMIN' };

  it('a super admin holds every right; others only theirs; non-admins none', () => {
    expect(hasAdminRight(superAdmin, 'SITE')).toBeTrue();
    expect(hasAdminRight(moderator, 'MODERATION')).toBeTrue();
    expect(hasAdminRight(moderator, 'SITE')).toBeFalse();
    expect(hasAdminRight(noRight, 'MODERATION')).toBeFalse();
    expect(hasAdminRight({ id: 'c', role: 'CLIENT', rights: ['MODERATION'] }, 'MODERATION')).toBeFalse();
    expect(hasAdminRight(null, 'MODERATION')).toBeFalse();
  });

  it('clients and workers need MODERATION, admins need STAFF', () => {
    expect(canManageAccount(moderator, { id: 'c', role: 'CLIENT' })).toBeTrue();
    expect(canManageAccount(moderator, { id: 'w', role: 'WORKER' })).toBeTrue();
    expect(canManageAccount(moderator, otherAdmin)).toBeFalse();
    expect(canManageAccount(staff, otherAdmin)).toBeTrue();
    expect(canManageAccount(staff, { id: 'w', role: 'WORKER' })).toBeFalse();
    expect(canManageAccount(superAdmin, otherAdmin)).toBeTrue();
  });

  it('nobody acts on a super admin or on their own account', () => {
    expect(canManageAccount(staff, superAdmin)).toBeFalse();
    expect(canManageAccount(superAdmin, { id: 's2', role: 'SUPER_ADMIN' })).toBeFalse();
    expect(canManageAccount(superAdmin, superAdmin)).toBeFalse();
    expect(canManageAccount(staff, staff)).toBeFalse();
    expect(canManageAccount(null, { id: 'c', role: 'CLIENT' })).toBeFalse();
  });

  it('rights are edited with STAFF, on admins only, never one\'s own', () => {
    expect(canEditRights(staff, otherAdmin)).toBeTrue();
    expect(canEditRights(superAdmin, otherAdmin)).toBeTrue();
    expect(canEditRights(moderator, otherAdmin)).toBeFalse();
    expect(canEditRights(staff, staff)).toBeFalse();
    expect(canEditRights(staff, superAdmin)).toBeFalse();
  });
});
