import {mapsSearchUrl} from './maps';

describe('mapsSearchUrl', () => {
  it('searches the address, with the zone of the profile when the address does not name it', () => {
    expect(mapsSearchUrl('Rue de Berne 12', 'Genève'))
      .toBe('https://www.google.com/maps/search/?api=1&query=Rue%20de%20Berne%2012%2C%20Gen%C3%A8ve');
    expect(mapsSearchUrl('Rue de Berne 12, 1201 Genève', 'genève'))
      .toBe('https://www.google.com/maps/search/?api=1&query=Rue%20de%20Berne%2012%2C%201201%20Gen%C3%A8ve');
    expect(mapsSearchUrl('Pâquis', null)).toBe('https://www.google.com/maps/search/?api=1&query=P%C3%A2quis');
  });

  it('gives no link without an address, and encodes what could break the URL', () => {
    expect(mapsSearchUrl('  ', 'Genève')).toBeNull();
    expect(mapsSearchUrl(null)).toBeNull();
    expect(mapsSearchUrl('a&b=c#d', '')).toBe('https://www.google.com/maps/search/?api=1&query=a%26b%3Dc%23d');
  });
});
