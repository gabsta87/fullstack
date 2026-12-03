/** Dates of the admin dashboard (Angular DatePipe formats): day, and day with time. */
export const ADMIN_DATE = 'dd.MM.yyyy';
export const ADMIN_DATE_TIME = 'dd.MM.yyyy HH:mm';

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
