export const UserRole = {
  WORKER: 'WORKER',
  CLIENT: 'CLIENT',
  ADMIN: 'ADMIN',
  SUPER_ADMIN: 'SUPER_ADMIN',
} as const;

export type UserRole = typeof UserRole[keyof typeof UserRole];

/** Mirror of AdminRight (backend). Super admins hold every right. */
export const AdminRight = {
  MODERATION: 'MODERATION',
  STAFF: 'STAFF',
  LEGAL: 'LEGAL',
  SITE: 'SITE',
} as const;

export type AdminRight = typeof AdminRight[keyof typeof AdminRight];

/** Display order of the rights (team table, invitation). */
export const ADMIN_RIGHTS: AdminRight[] = [AdminRight.MODERATION, AdminRight.STAFF, AdminRight.LEGAL, AdminRight.SITE];
