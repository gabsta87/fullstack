import { AdminRight, UserRole } from '../models/roles';

type Account = { id?: string; role?: string; rights?: readonly string[] | null };

/** Same rule as the backend (Admin.effectiveRights): a super admin holds every right. */
export function hasAdminRight(account: Account | null | undefined, right: AdminRight): boolean {
  if (!account) return false;
  if (account.role === UserRole.SUPER_ADMIN) return true;
  return account.role === UserRole.ADMIN && !!account.rights?.includes(right);
}

/**
 * Same rule as the backend (AdminController.requireAuthorityOver): acting on a client or a worker needs the
 * MODERATION right, on an admin the STAFF right; nobody acts on a super admin or on their own account.
 * Only hides buttons: the backend refuses the request anyway.
 */
export function canManageAccount(actor: Account | null | undefined, target: { id?: string; role?: string }): boolean {
  if (!actor || actor.id === target.id) return false;
  if (target.role === UserRole.SUPER_ADMIN) return false;
  if (target.role === UserRole.ADMIN) return hasAdminRight(actor, AdminRight.STAFF);
  return hasAdminRight(actor, AdminRight.MODERATION);
}

/** Changing an admin's rights (AdminTeamController): the STAFF right, never on a super admin nor on oneself. */
export function canEditRights(actor: Account | null | undefined, target: { id?: string; role?: string }): boolean {
  return !!actor && actor.id !== target.id && target.role === UserRole.ADMIN && hasAdminRight(actor, AdminRight.STAFF);
}
