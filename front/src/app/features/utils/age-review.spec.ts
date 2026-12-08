import {ageOn, birthdateCheck, imageStyle, NEUTRAL_ADJUST} from './age-review';

describe('age-review', () => {
  it('computes the age on a given day, birthday included', () => {
    expect(ageOn('2000-06-15', '2026-06-14')).toBe(25);
    expect(ageOn('2000-06-15', '2026-06-15')).toBe(26);
    expect(ageOn('2000-02-30', '2026-06-15')).toBeNull();
    expect(ageOn('15/06/2000', '2026-06-15')).toBeNull();
  });

  it('refuses to approve an empty, invalid, future or minor birthdate', () => {
    const today = '2026-12-08';
    expect(birthdateCheck('', '1995-04-12', today)).toEqual({age: null, state: 'empty', canApprove: false});
    expect(birthdateCheck('2027-01-01', null, today).state).toBe('invalid');
    expect(birthdateCheck('2008-12-09', null, today)).toEqual({age: 17, state: 'minor', canApprove: false});
    expect(birthdateCheck('2008-12-08', null, today)).toEqual({age: 18, state: 'same', canApprove: true});
  });

  it('flags a birthdate different from the declared one, without blocking', () => {
    expect(birthdateCheck('1995-04-12', '1990-01-01', '2026-12-08')).toEqual({age: 31, state: 'different', canApprove: true});
    expect(birthdateCheck('1995-04-12', '1995-04-12', '2026-12-08').state).toBe('same');
  });

  it('turns adjustments into CSS', () => {
    expect(imageStyle(NEUTRAL_ADJUST)).toEqual({transform: 'rotate(0deg) scale(1)', filter: 'brightness(100%) contrast(100%)'});
    expect(imageStyle({zoom: 2, rotation: 90, brightness: 150, contrast: 80})['transform']).toBe('rotate(90deg) scale(2)');
  });
});
