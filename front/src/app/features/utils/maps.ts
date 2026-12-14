/**
 * Link opening the advertiser's address in Google Maps (a search URL: no key, no cookie on Venus, Google is reached
 * only if the visitor clicks). The zone of the profile is added when the address does not name it already, so that
 * "Rue de Berne 12" or "Pâquis" are looked for in the right city.
 */
export function mapsSearchUrl(address: string | null | undefined, zone?: string | null): string | null {
  const text = (address ?? '').trim();
  if (!text) return null;
  const place = (zone ?? '').trim();
  const query = place && !text.toLowerCase().includes(place.toLowerCase()) ? `${text}, ${place}` : text;
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(query)}`;
}
