/** Same rule as the server (Admin.isPseudonym): an admin's pseudonym is not empty and not an email address. */
export function isPseudonym(name: string | null | undefined): boolean {
  return !!name && name.trim().length > 0 && !name.includes('@');
}
