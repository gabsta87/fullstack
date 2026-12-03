/**
 * Dates of the admin dashboard: European (31.12.2026) or American (12/31/2026) display, chosen by the admin
 * and remembered on this browser, and filtering by a range of days.
 */
export type DateStyle = 'eu' | 'us';

export const DATE_STYLES: DateStyle[] = ['eu', 'us'];
const STORAGE_KEY = 'admin_date_style';

export function readDateStyle(): DateStyle {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'us' ? 'us' : 'eu';
  } catch {
    return 'eu';
  }
}

export function saveDateStyle(style: DateStyle): void {
  try {
    localStorage.setItem(STORAGE_KEY, style);
  } catch {
    // Private mode: the choice lasts for this page only
  }
}

/** Angular DatePipe format of a day, or of a day and time. */
export function dateFormat(style: DateStyle, withTime = false): string {
  if (style === 'us') return withTime ? 'MM/dd/yyyy h:mm a' : 'MM/dd/yyyy';
  return withTime ? 'dd.MM.yyyy HH:mm' : 'dd.MM.yyyy';
}

/**
 * Local day (yyyy-MM-dd) of a server date: a plain day (birthdate) is kept as is,
 * an instant or a date-time is read in the browser's time zone. Null if missing or unreadable.
 */
export function localDay(value: string | null | undefined): string | null {
  if (!value) return null;
  if (/^\d{4}-\d{2}-\d{2}$/.test(value)) return value;
  const date = new Date(value);
  if (isNaN(date.getTime())) return null;
  const pad = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** Days given by date inputs (yyyy-MM-dd), both included; an empty bound does not limit. */
export interface DateRange {
  from: string | null;
  to: string | null;
}

export const EMPTY_DATE_RANGE: DateRange = { from: null, to: null };

export function inDateRange(value: string | null | undefined, range: DateRange): boolean {
  if (!range.from && !range.to) return true;
  const day = localDay(value);
  if (!day) return false;
  return (!range.from || day >= range.from) && (!range.to || day <= range.to);
}
