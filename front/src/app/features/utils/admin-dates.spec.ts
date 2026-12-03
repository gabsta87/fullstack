import { dateFormat, inDateRange, localDay, readDateStyle, saveDateStyle } from './admin-dates';

describe('admin dates', () => {
  afterEach(() => localStorage.removeItem('admin_date_style'));

  it('formats days the European or the American way', () => {
    expect(dateFormat('eu')).toBe('dd.MM.yyyy');
    expect(dateFormat('eu', true)).toBe('dd.MM.yyyy HH:mm');
    expect(dateFormat('us')).toBe('MM/dd/yyyy');
    expect(dateFormat('us', true)).toBe('MM/dd/yyyy h:mm a');
  });

  it('remembers the chosen style, European by default', () => {
    expect(readDateStyle()).toBe('eu');
    saveDateStyle('us');
    expect(readDateStyle()).toBe('us');
    localStorage.setItem('admin_date_style', 'anything');
    expect(readDateStyle()).toBe('eu');
  });

  it('reads plain days as they are and date-times in local time', () => {
    expect(localDay('1994-05-12')).toBe('1994-05-12');
    expect(localDay('2026-12-03T10:15:00')).toBe('2026-12-03');
    expect(localDay('not a date')).toBeNull();
    expect(localDay(null)).toBeNull();
  });

  it('keeps the days of the range, bounds included', () => {
    const range = { from: '2026-12-01', to: '2026-12-03' };
    expect(inDateRange('2026-12-01T00:00:00', range)).toBeTrue();
    expect(inDateRange('2026-12-03T23:59:00', range)).toBeTrue();
    expect(inDateRange('2026-11-30T23:59:00', range)).toBeFalse();
    expect(inDateRange('2026-12-04T00:00:00', range)).toBeFalse();
    expect(inDateRange('2026-12-10', { from: '2026-12-05', to: null })).toBeTrue();
    expect(inDateRange(null, range)).toBeFalse();
    expect(inDateRange(null, { from: null, to: null })).toBeTrue();
  });
});
