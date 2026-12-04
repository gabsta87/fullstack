/**
 * Columns of the admin users table that an admin may hide (the user name always shows). The choice is kept in this
 * browser (localStorage), per admin page, never sent to the server.
 */
export const USER_COLUMNS = ['email', 'role', 'createdAt', 'birthdate', 'banned', 'locked', 'status',
  'certification', 'certifiedAt', 'actions'] as const;
export type UserColumn = typeof USER_COLUMNS[number];

const STORAGE_KEY = 'venus.admin.userColumns';

/** The saved choice, or every column; unknown names (older versions) are dropped. */
export function loadUserColumns(storage: Pick<Storage, 'getItem'> = localStorage): UserColumn[] {
  try {
    const saved = JSON.parse(storage.getItem(STORAGE_KEY) ?? 'null');
    if (!Array.isArray(saved)) return [...USER_COLUMNS];
    return USER_COLUMNS.filter(c => saved.includes(c));
  } catch {
    return [...USER_COLUMNS];
  }
}

export function saveUserColumns(columns: readonly string[], storage: Pick<Storage, 'setItem'> = localStorage): UserColumn[] {
  const kept = USER_COLUMNS.filter(c => columns.includes(c));
  storage.setItem(STORAGE_KEY, JSON.stringify(kept));
  return kept;
}
