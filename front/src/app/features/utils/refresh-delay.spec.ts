import { inactivityState, refreshDelay } from './refresh-delay';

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

describe('inactivityState', () => {
  const now = Date.parse('2026-12-08T12:00:00Z');

  it('says nothing within a day of the last refresh', () => {
    expect(inactivityState('2026-12-13T08:00:00Z', '2026-12-08T08:00:00Z', now)).toBeNull();
  });

  it('warns after a day, with the date the profile turns unavailable', () => {
    expect(inactivityState('2026-12-11T08:00:00Z', '2026-12-06T08:00:00Z', now))
      .toEqual({ inactive: false, from: new Date('2026-12-11T08:00:00Z') });
  });

  it('says it is unavailable once the date is past', () => {
    expect(inactivityState('2026-12-08T11:00:00Z', '2026-12-03T11:00:00Z', now)?.inactive).toBeTrue();
  });

  it('is null without a valid date', () => {
    expect(inactivityState(null, null, now)).toBeNull();
    expect(inactivityState('nope', null, now)).toBeNull();
  });
});
