/** BCP 47 tag of a site language code (UA is the flag code, Ukrainian is "uk"). */
export function localeOf(code: string | null | undefined): string {
  const c = (code ?? 'en').toLowerCase();
  return c === 'ua' ? 'uk' : c;
}

/**
 * "3 hours ago", "yesterday", "now"… in the site language, from an ISO date (empty when missing or invalid).
 * The largest whole unit is used: minutes under an hour, hours under a day, then days.
 */
export function timeAgo(iso: string | null | undefined, code: string, now = Date.now()): string {
  if (!iso) return '';
  const then = new Date(iso).getTime();
  if (isNaN(then)) return '';
  const minutes = Math.max(0, Math.floor((now - then) / 60_000));
  const format = new Intl.RelativeTimeFormat(localeOf(code), { numeric: 'auto' });
  if (minutes < 1) return format.format(0, 'second');
  if (minutes < 60) return format.format(-minutes, 'minute');
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return format.format(-hours, 'hour');
  return format.format(-Math.floor(hours / 24), 'day');
}
