import {
  addDays, applyBrush, brushMode, daysBetween, presenceSummary, presenceToday, toDayMap, toStays, upcomingStays,
  PRESENCE_HORIZON_DAYS
} from './presence';

describe('presence calendar', () => {
  const today = '2026-12-14';

  it('counts days across months, years and daylight saving changes', () => {
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01');
    expect(addDays('2027-03-27', 2)).toBe('2027-03-29');
    expect(addDays('2028-02-28', 1)).toBe('2028-02-29');
    expect(daysBetween('2027-03-27', '2027-03-29')).toBe(2);
    expect(daysBetween('2026-12-14', '2026-12-14')).toBe(0);
  });

  it('gives today in Switzerland', () => {
    // 23:30 UTC on the 14th is already the 15th in Zurich (winter, UTC+1)
    expect(presenceToday(new Date(Date.UTC(2026, 11, 14, 23, 30)))).toBe('2026-12-15');
  });

  it('merges following days of the same zone into one stay, and splits on another zone or a gap', () => {
    const map = toDayMap([{start: '2026-12-15', end: '2026-12-16', zoneId: 1}, {start: '2026-12-17', end: '2026-12-17', zoneId: 1},
      {start: '2026-12-18', end: '2026-12-19', zoneId: 2}, {start: '2026-12-21', end: '2026-12-21', zoneId: 2}]);
    expect(toStays(map)).toEqual([
      {start: '2026-12-15', end: '2026-12-17', zoneId: 1},
      {start: '2026-12-18', end: '2026-12-19', zoneId: 2},
      {start: '2026-12-21', end: '2026-12-21', zoneId: 2},
    ]);
  });

  it('marks from the first click to the second, in either order; the same day twice marks one day', () => {
    let map = new Map<string, number>();
    expect(brushMode(map, '2026-12-19')).toBe('paint');
    map = applyBrush(map, '2026-12-19', '2026-12-15', 'paint', 1, today);
    expect(toStays(map)).toEqual([{start: '2026-12-15', end: '2026-12-19', zoneId: 1}]);
    map = applyBrush(map, '2026-12-24', '2026-12-24', 'paint', 2, today);
    expect(toStays(map)[1]).toEqual({start: '2026-12-24', end: '2026-12-24', zoneId: 2});
  });

  it('erases with the same gesture started on a marked day: shortens, splits or removes a stay', () => {
    let map = toDayMap([{start: '2026-12-15', end: '2026-12-25', zoneId: 1}]);
    expect(brushMode(map, '2026-12-23')).toBe('erase');
    map = applyBrush(map, '2026-12-23', '2026-12-25', 'erase', 1, today);
    expect(toStays(map)).toEqual([{start: '2026-12-15', end: '2026-12-22', zoneId: 1}]);
    map = applyBrush(map, '2026-12-18', '2026-12-19', 'erase', 1, today);
    expect(toStays(map).length).toBe(2);
    map = applyBrush(map, '2026-12-15', '2026-12-22', 'erase', 1, today);
    expect(toStays(map)).toEqual([]);
  });

  it('paints over another zone, and never marks past days or days beyond the horizon', () => {
    let map = toDayMap([{start: '2026-12-15', end: '2026-12-20', zoneId: 1}]);
    map = applyBrush(map, '2026-12-10', '2026-12-17', 'paint', 2, today);
    expect(toStays(map)).toEqual([
      {start: '2026-12-14', end: '2026-12-17', zoneId: 2},
      {start: '2026-12-18', end: '2026-12-20', zoneId: 1},
    ]);
    map = applyBrush(new Map(), addDays(today, PRESENCE_HORIZON_DAYS - 1), addDays(today, PRESENCE_HORIZON_DAYS + 5), 'paint', 1, today);
    expect(toStays(map)).toEqual([{start: addDays(today, PRESENCE_HORIZON_DAYS - 1), end: addDays(today, PRESENCE_HORIZON_DAYS), zoneId: 1}]);
  });

  it('summarises for visitors: days left of the stay under way (today included) and the next stay', () => {
    const stays = [
      {start: '2027-01-03', end: '2027-01-08', zoneId: 2},
      {start: '2026-12-10', end: '2026-12-18', zoneId: 1},
      {start: '2026-12-01', end: '2026-12-05', zoneId: 1},
    ];
    const summary = presenceSummary(stays, today);
    expect(summary.current?.stay.end).toBe('2026-12-18');
    expect(summary.current?.daysLeft).toBe(5);
    expect(summary.next?.start).toBe('2027-01-03');
    expect(presenceSummary(stays, '2026-12-18').current?.daysLeft).toBe(1);
    expect(presenceSummary(stays, '2026-12-20')).toEqual({current: null, next: stays[0]});
    expect(presenceSummary([], today)).toEqual({current: null, next: null});
    expect(upcomingStays(stays, today).length).toBe(2);
  });
});
