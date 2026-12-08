import {ageOn, birthdateCheck, imageStyle, NEUTRAL_ADJUST, panBy, zoomBy} from './age-review';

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
    expect(imageStyle(NEUTRAL_ADJUST)).toEqual({transform: 'translate(0px, 0px) rotate(0deg) scale(1)', filter: 'brightness(100%) contrast(100%)'});
    expect(imageStyle({zoom: 2, rotation: 90, x: 10, y: -5, brightness: 150, contrast: 80})['transform']).toBe('translate(10px, -5px) rotate(90deg) scale(2)');
  });

  it('zooms between 1 and 6, and centres the image again at 1', () => {
    expect(zoomBy({...NEUTRAL_ADJUST, zoom: 5.8}, 0.5).zoom).toBe(6);
    const back = zoomBy({...NEUTRAL_ADJUST, zoom: 1.5, x: 40, y: 30}, -0.5);
    expect([back.zoom, back.x, back.y]).toEqual([1, 0, 0]);
  });

  it('moves only a zoomed image, and not out of the frame', () => {
    expect(panBy(NEUTRAL_ADJUST, 50, 50, 400, 300)).toBe(NEUTRAL_ADJUST);
    const moved = panBy({...NEUTRAL_ADJUST, zoom: 2}, 1000, -20, 400, 300);
    expect([moved.x, moved.y]).toEqual([300, -20]);
  });
});
