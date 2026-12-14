/**
 * Presence calendar of the advertisers: the days they expect to be in a city. Only a forecast (never a booking).
 * Days are ISO strings ("2026-12-15"), Swiss days; the arithmetic is done in UTC so that no time zone or daylight
 * saving change can shift a day.
 */
export interface PresenceStay {
  start: string;
  end: string;
  zoneId: number;
  zoneName?: string;
}

/** Same limit as the server (PresenceCalendar.HORIZON_DAYS). */
export const PRESENCE_HORIZON_DAYS = 365;

/** Today in Switzerland. */
export function presenceToday(now: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', {timeZone: 'Europe/Zurich', year: 'numeric', month: '2-digit', day: '2-digit'}).format(now);
}

function toUtc(day: string): Date {
  const [y, m, d] = day.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d));
}

export function addDays(day: string, days: number): string {
  const date = toUtc(day);
  date.setUTCDate(date.getUTCDate() + days);
  return date.toISOString().slice(0, 10);
}

/** Days from a to b (b - a). */
export function daysBetween(a: string, b: string): number {
  return Math.round((toUtc(b).getTime() - toUtc(a).getTime()) / 86_400_000);
}

/** Day → zone of the stay that includes it. */
export function toDayMap(stays: PresenceStay[]): Map<string, number> {
  const map = new Map<string, number>();
  for (const stay of stays) {
    for (let day = stay.start; day <= stay.end; day = addDays(day, 1)) map.set(day, stay.zoneId);
  }
  return map;
}

/** Back to stays: following days of the same zone make one stay. */
export function toStays(map: Map<string, number>): PresenceStay[] {
  const days = [...map.keys()].sort();
  const stays: PresenceStay[] = [];
  for (const day of days) {
    const zoneId = map.get(day)!;
    const last = stays[stays.length - 1];
    if (last && last.zoneId === zoneId && addDays(last.end, 1) === day) last.end = day;
    else stays.push({start: day, end: day, zoneId});
  }
  return stays;
}

/** The second click erases when the first one was on a marked day, otherwise it marks the days in that zone. */
export type BrushMode = 'paint' | 'erase';

export function brushMode(map: Map<string, number>, anchor: string): BrushMode {
  return map.has(anchor) ? 'erase' : 'paint';
}

/**
 * Applies a gesture from `anchor` to `day` (either order, both included): marks the days in `zoneId` (over other
 * zones too) or erases them. Days before today or beyond the horizon are left out.
 */
export function applyBrush(map: Map<string, number>, anchor: string, day: string, mode: BrushMode, zoneId: number,
                           today: string): Map<string, number> {
  const next = new Map(map);
  const from = anchor <= day ? anchor : day;
  const to = anchor <= day ? day : anchor;
  const last = addDays(today, PRESENCE_HORIZON_DAYS);
  for (let d = from < today ? today : from; d <= to && d <= last; d = addDays(d, 1)) {
    if (mode === 'erase') next.delete(d);
    else next.set(d, zoneId);
  }
  return next;
}

/** Stays not over yet (past days are never shown). */
export function upcomingStays(stays: PresenceStay[] | null | undefined, today: string): PresenceStay[] {
  return (stays ?? []).filter(s => s.end >= today).sort((a, b) => a.start.localeCompare(b.start));
}

export interface PresenceSummary {
  /** The stay under way, with the days left including today (1 = last day). */
  current: { stay: PresenceStay; daysLeft: number } | null;
  /** The next stay after the current one (or the first one to come). */
  next: PresenceStay | null;
}

export function presenceSummary(stays: PresenceStay[] | null | undefined, today: string): PresenceSummary {
  const upcoming = upcomingStays(stays, today);
  const currentStay = upcoming.find(s => s.start <= today) ?? null;
  const next = upcoming.find(s => s.start > today) ?? null;
  return {
    current: currentStay ? {stay: currentStay, daysLeft: daysBetween(today, currentStay.end) + 1} : null,
    next,
  };
}
