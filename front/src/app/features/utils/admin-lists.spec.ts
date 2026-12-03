import { normalizeSearch, searchServices, searchZones, ZoneRow } from './admin-lists';

describe('admin lists search', () => {
  const zones: ZoneRow[] = [
    { id: 1, name: 'Genève', level: 0, parentId: null, childCount: 2 },
    { id: 11, name: 'Plainpalais', level: 1, parentId: 1, childCount: 0 },
    { id: 12, name: 'Carouge', level: 1, parentId: 1, childCount: 0 },
    { id: 2, name: 'Vaud', level: 0, parentId: null, childCount: 1 },
    { id: 21, name: 'Lausanne', level: 1, parentId: 2, childCount: 0 },
  ];

  it('ignores accents and case', () => {
    expect(normalizeSearch(' GenÈve ')).toBe('geneve');
  });

  it('without text: regions, and the places of expanded regions only', () => {
    expect(searchZones(zones, new Set([2]), '').map(z => z.id)).toEqual([1, 2, 21]);
  });

  it('a place is shown with its region, a region with its places', () => {
    expect(searchZones(zones, new Set(), 'carouge').map(z => z.id)).toEqual([1, 12]);
    expect(searchZones(zones, new Set(), 'geneve').map(z => z.id)).toEqual([1, 11, 12]);
    expect(searchZones(zones, new Set(), 'zzz')).toEqual([]);
  });

  it('finds services by name or description', () => {
    const services = [{ name: 'Massage', description: 'Relaxant' }, { name: 'Dîner', description: null }];
    expect(searchServices(services, 'diner').map(s => s.name)).toEqual(['Dîner']);
    expect(searchServices(services, 'relax').map(s => s.name)).toEqual(['Massage']);
    expect(searchServices(services, '').length).toBe(2);
  });
});
