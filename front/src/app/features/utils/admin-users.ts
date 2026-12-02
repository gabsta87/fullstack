import { AdminUser } from '../models/user.model';

/** Statuses of the admin users table filter (besides the role filter). */
export const USER_STATUS_FILTERS = [
  'MINOR', 'REPORTED', 'BANNED', 'LOCKED', 'HIDDEN', 'INCOMPLETE', 'CERT_PENDING', 'CERT_REJECTED'
] as const;
export type UserStatusFilter = typeof USER_STATUS_FILTERS[number];

/** Same list as Worker.REQUIRED_FIELDS (backend): a missing one keeps the profile private. */
const REQUIRED_FIELDS = ['USERNAME', 'EMAIL', 'DESCRIPTION', 'LOCATION', 'PHONE', 'BIRTHDATE', 'SERVICES', 'PHOTOS'];

/** An advertiser declaring an age under 18: shown in red to the admins. */
export function isMinorUser(user: Pick<AdminUser, 'profileIssues'>): boolean {
  return !!user.profileIssues?.includes('MINOR');
}

/** A certification photo waiting for an admin. */
export function certificationNeedsAction(user: Pick<AdminUser, 'certificationStatus'>): boolean {
  return user.certificationStatus === 'PENDING_APPROVAL';
}

/** The certification column links to the request once a photo was reviewed or is waiting for review. */
export function hasCertificationToOpen(user: Pick<AdminUser, 'role' | 'certificationStatus'>): boolean {
  return user.role === 'WORKER'
    && ['PENDING_APPROVAL', 'CERTIFIED', 'REJECTED', 'NEEDS_REVISION'].includes(user.certificationStatus ?? '');
}

export function matchesUserStatus(user: AdminUser, filter: UserStatusFilter, reportedIds: ReadonlySet<string>): boolean {
  switch (filter) {
    case 'MINOR': return isMinorUser(user);
    case 'REPORTED': return reportedIds.has(user.id);
    case 'BANNED': return user.banned;
    case 'LOCKED': return user.locked;
    case 'HIDDEN': return user.hidden;
    case 'INCOMPLETE': return !!user.profileIssues?.some(issue => REQUIRED_FIELDS.includes(issue));
    case 'CERT_PENDING': return certificationNeedsAction(user);
    case 'CERT_REJECTED': return user.certificationStatus === 'REJECTED';
  }
}

/** The users matching the status filter (all of them without a filter). */
export function filterUsersByStatus(users: AdminUser[], filter: UserStatusFilter | null,
                                    reportedIds: ReadonlySet<string>): AdminUser[] {
  return filter ? users.filter(user => matchesUserStatus(user, filter, reportedIds)) : users;
}
