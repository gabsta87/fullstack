import {AdminLegalText} from '../models/admin-legal.model';
import {InputLimits} from './input-limits';

/** Texts shown first in the tab, in this order; any other text published through the API follows. */
export const KNOWN_LEGAL_KEYS = ['WORKER_TERMS', 'ADULT_NOTICE'];

/** The current version of each text, by key then language: {WORKER_TERMS: {fr: ..., en: ...}}. */
export function byKeyAndLanguage(texts: readonly AdminLegalText[]): Record<string, Record<string, AdminLegalText>> {
  const table: Record<string, Record<string, AdminLegalText>> = {};
  for (const t of texts) (table[t.key] ??= {})[t.language] = t;
  return table;
}

/** The texts of the tab: the known ones first, then the others alphabetically. */
export function legalKeys(texts: readonly AdminLegalText[]): string[] {
  const others = [...new Set(texts.map(t => t.key))].filter(k => !KNOWN_LEGAL_KEYS.includes(k)).sort();
  return [...KNOWN_LEGAL_KEYS.filter(k => texts.some(t => t.key === k)), ...others];
}

/** Why a draft cannot be published (a key of admin.legal), or null when it can. */
export function draftProblem(draft: string, current: string | null): 'empty' | 'too_long' | 'unchanged' | null {
  if (!draft.trim()) return 'empty';
  if (draft.length > InputLimits.LEGAL_CONTENT_MAX) return 'too_long';
  if (current !== null && draft === current) return 'unchanged';
  return null;
}
