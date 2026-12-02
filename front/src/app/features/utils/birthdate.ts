/** Mirror of Worker.MAX_AGE (backend): older birthdates are refused. */
export const BIRTHDATE_MAX_AGE = 120;
export const ADULT_AGE = 18;

/** Local calendar date as "yyyy-MM-dd" (the format of date inputs and of the backend). */
export function isoDate(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function yearsBefore(today: Date, years: number): Date {
  return new Date(today.getFullYear() - years, today.getMonth(), today.getDate());
}

/** Limits of the date picker: adults only (the calendar opens on adult dates, never on future ones). */
export function birthdateBounds(today = new Date()): { min: string; max: string } {
  return { min: isoDate(yearsBefore(today, BIRTHDATE_MAX_AGE)), max: isoDate(yearsBefore(today, ADULT_AGE)) };
}

/**
 * Same checks as the backend (Worker.parseAndSetBirthdate): a real calendar date, not in the future,
 * at most 120 years ago. Empty is allowed (clears the date). Returns a message key or null.
 */
export function birthdateError(value: string | null | undefined, today = new Date()): string | null {
  if (!value) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value);
  if (!match) return 'birthdate_invalid';
  const [y, m, d] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const date = new Date(y, m - 1, d);
  if (date.getFullYear() !== y || date.getMonth() !== m - 1 || date.getDate() !== d) return 'birthdate_invalid';
  if (value > isoDate(today) || value < birthdateBounds(today).min) return 'birthdate_invalid';
  return null;
}

/** A valid birthdate giving an age under 18 (the profile then stays invisible). */
export function isMinorBirthdate(value: string | null | undefined, today = new Date()): boolean {
  return !!value && !birthdateError(value, today) && value > birthdateBounds(today).max;
}
