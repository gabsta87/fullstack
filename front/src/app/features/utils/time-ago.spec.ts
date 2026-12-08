import {localeOf, timeAgo} from './time-ago';

describe('timeAgo', () => {
  const now = Date.parse('2026-12-08T12:00:00Z');
  const ago = (ms: number) => new Date(now - ms).toISOString();

  it('uses the largest whole unit', () => {
    expect(timeAgo(ago(0), 'EN', now)).toBe('now');
    expect(timeAgo(ago(5 * 60_000), 'EN', now)).toBe('5 minutes ago');
    expect(timeAgo(ago(3 * 3_600_000 + 59 * 60_000), 'EN', now)).toBe('3 hours ago');
    expect(timeAgo(ago(26 * 3_600_000), 'EN', now)).toBe('yesterday');
    expect(timeAgo(ago(4 * 86_400_000), 'EN', now)).toBe('4 days ago');
  });

  it('speaks the site language', () => {
    expect(timeAgo(ago(2 * 3_600_000), 'FR', now)).toBe('il y a 2 heures');
    expect(localeOf('UA')).toBe('uk');
  });

  it('is empty without a valid date, and never in the future', () => {
    expect(timeAgo(null, 'EN', now)).toBe('');
    expect(timeAgo('not a date', 'EN', now)).toBe('');
    expect(timeAgo(new Date(now + 60_000).toISOString(), 'EN', now)).toBe('now');
  });
});
