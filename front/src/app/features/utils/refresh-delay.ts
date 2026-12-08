/**
 * Time left before the next refresh, rounded up to the minute (never "in 0 min" while it is still refused).
 * Null when a refresh is possible now.
 */
export function refreshDelay(nextAvailableAt: string | null | undefined, now = Date.now()): { hours: number; minutes: number } | null {
  if (!nextAvailableAt) return null;
  const ms = new Date(nextAvailableAt).getTime() - now;
  if (isNaN(ms) || ms <= 0) return null;
  const total = Math.ceil(ms / 60_000);
  return { hours: Math.floor(total / 60), minutes: total % 60 };
}

/** A day without a refresh: the advertiser is reminded that the profile will turn unavailable. */
export const INACTIVITY_WARNING_MS = 24 * 3_600_000;

/**
 * Inactivity of the advertiser's own profile (see Worker.isInactive on the server): null while refreshed within
 * the last day; otherwise whether visitors already see it as unavailable, and from when.
 */
export function inactivityState(inactiveFrom: string | null | undefined, lastRefreshed: string | null | undefined,
                                now = Date.now()): { inactive: boolean; from: Date } | null {
  if (!inactiveFrom) return null;
  const from = new Date(inactiveFrom);
  if (isNaN(from.getTime())) return null;
  if (from.getTime() <= now) return { inactive: true, from };
  const last = lastRefreshed ? new Date(lastRefreshed).getTime() : NaN;
  if (!isNaN(last) && now - last < INACTIVITY_WARNING_MS) return null;
  return { inactive: false, from };
}
