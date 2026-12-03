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
