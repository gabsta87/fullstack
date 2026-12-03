/** Searches of the Services and Zones tabs (accents and case ignored). */

export interface ZoneRow {
  id: number;
  name: string;
  level: number;
  parentId: number | null;
  childCount: number;
}

/** Lower case without accents: "Genève" is found with "geneve". */
export function normalizeSearch(value: string | null | undefined): string {
  return (value ?? '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();
}

/** Services whose name or description contains the text (all without text). */
export function searchServices<T extends { name: string; description?: string | null }>(services: T[], text: string): T[] {
  const query = normalizeSearch(text);
  if (!query) return services;
  return services.filter(s => normalizeSearch(s.name).includes(query) || normalizeSearch(s.description).includes(query));
}

/**
 * Zone rows to show. Without text: the regions, and the places of the expanded regions.
 * With a text: the matching zones, each place with its region (for context), each matching region with its places.
 */
export function searchZones(rows: ZoneRow[], expanded: ReadonlySet<number>, text: string): ZoneRow[] {
  const query = normalizeSearch(text);
  if (!query) return rows.filter(z => z.level === 0 || (z.parentId !== null && expanded.has(z.parentId)));
  const matches = (z: ZoneRow) => normalizeSearch(z.name).includes(query);
  const matchingRegions = new Set(rows.filter(z => z.level === 0 && matches(z)).map(z => z.id));
  const regionsOfMatchingPlaces = new Set(rows.filter(z => z.level === 1 && matches(z)).map(z => z.parentId));
  return rows.filter(z => z.level === 0
    ? matchingRegions.has(z.id) || regionsOfMatchingPlaces.has(z.id)
    : matches(z) || (z.parentId !== null && matchingRegions.has(z.parentId)));
}
