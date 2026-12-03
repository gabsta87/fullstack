import { refreshDelay } from './refresh-delay';

describe('refreshDelay', () => {
  const now = Date.parse('2026-12-03T15:00:00Z');

  it('gives hours and minutes left, rounded up to the minute', () => {
    expect(refreshDelay('2026-12-04T14:59:30Z', now)).toEqual({ hours: 24, minutes: 0 });
    expect(refreshDelay('2026-12-03T18:20:00Z', now)).toEqual({ hours: 3, minutes: 20 });
    expect(refreshDelay('2026-12-03T15:00:10Z', now)).toEqual({ hours: 0, minutes: 1 });
  });

  it('is null when a refresh is possible now', () => {
    expect(refreshDelay(null, now)).toBeNull();
    expect(refreshDelay('2026-12-03T14:59:00Z', now)).toBeNull();
    expect(refreshDelay('not a date', now)).toBeNull();
  });
});
