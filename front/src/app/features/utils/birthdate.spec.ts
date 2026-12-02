import { birthdateBounds, birthdateError, isoDate } from './birthdate';

describe('birthdate utils', () => {
  const today = new Date(2026, 11, 2); // 2 December 2026

  it('formats local dates', () => {
    expect(isoDate(new Date(2000, 0, 5))).toBe('2000-01-05');
  });

  it('limits the picker to adults, at most 120 years old', () => {
    expect(birthdateBounds(today)).toEqual({ min: '1906-12-02', max: '2008-12-02' });
  });

  it('accepts empty and real past dates', () => {
    expect(birthdateError('', today)).toBeNull();
    expect(birthdateError(null, today)).toBeNull();
    expect(birthdateError('1994-05-12', today)).toBeNull();
    expect(birthdateError('2026-12-02', today)).toBeNull(); // today: valid date, but a minor
  });

  it('refuses incomplete, impossible, future and too old dates (instead of sending them)', () => {
    for (const value of ['0002-11-02', '1994-02-30', '2026-12-03', '2030-01-01', '1906-12-01', '1994-5-12', 'abc']) {
      expect(birthdateError(value, today)).withContext(value).toBe('birthdate_invalid');
    }
  });
});
