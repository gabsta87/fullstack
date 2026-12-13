import { parsePhoneNumberFromString } from 'libphonenumber-js/min';
import { DirectoryCategory } from '../models/directory.model';

/** Numbers typed without an international prefix are read as Swiss numbers when they are valid ones. */
const DEFAULT_COUNTRY = 'CH';
/** Mirror of PhoneNumbers (backend): what may be typed, and the digits of a number kept without a country. */
const TYPED = /^\+?[0-9 .\-/()]+$/;
const NATIONAL_DIGITS_MIN = 6;
const NATIONAL_DIGITS_MAX = 15;
const DIRECTORY_PHONE_INPUT_MAX = 32;

/** Mirror of InputLimits.DIRECTORY_COMMENT_MAX (backend). */
export const DIRECTORY_COMMENT_MAX = 1000;
export const DIRECTORY_HIDE_REASON_MAX = 500;

/**
 * How a number is read: with its international prefix (any country), Swiss (no prefix, valid in Switzerland),
 * or of an unknown country (no prefix, not Swiss: kept as typed, digits only).
 */
export type DirectoryPhoneKind = 'international' | 'swiss' | 'unknown_country';

export interface DirectoryPhone {
  /** Stored form: E.164 ("+41791234567"), or digits only for an unknown country ("015123456789"). */
  value: string;
  kind: DirectoryPhoneKind;
}

/**
 * Same rules as PhoneNumbers (backend), which checks and normalizes the number again: every way of typing the
 * same number gives the same value. Null when it cannot be a phone number.
 */
export function parseDirectoryPhone(input: string | null | undefined): DirectoryPhone | null {
  const typed = input?.trim() ?? '';
  if (!typed || typed.length > DIRECTORY_PHONE_INPUT_MAX || !TYPED.test(typed)) return null;
  const digits = typed.replace(/[^0-9]/g, '');
  const international = typed.startsWith('+') || digits.startsWith('00');
  const parsed = parsePhoneNumberFromString(typed, DEFAULT_COUNTRY);
  if (parsed?.isValid()) return { value: parsed.number, kind: international ? 'international' : 'swiss' };
  if (international || digits.length < NATIONAL_DIGITS_MIN || digits.length > NATIONAL_DIGITS_MAX) return null;
  return { value: digits, kind: 'unknown_country' };
}

/** The stored form of a number (see parseDirectoryPhone), or null when it cannot be a phone number. */
export function normalizeDirectoryPhone(input: string | null | undefined): string | null {
  return parseDirectoryPhone(input)?.value ?? null;
}

/** Reasons are only for ratings of 3 or less (same rule as the backend). */
export function categoriesAllowed(score: number | null): boolean {
  return score !== null && score <= 3;
}

/** Message key of the first problem of a rating form, or null when it can be sent. */
export function ratingFormError(score: number | null, categories: DirectoryCategory[], comment: string): string | null {
  if (score === null || !Number.isInteger(score) || score < 1 || score > 5) return 'directory_score_required';
  if (!categoriesAllowed(score) && categories.length > 0) return 'directory_reasons_low_scores';
  if (categories.includes('OTHER') && !comment.trim()) return 'directory_other_needs_comment';
  if (comment.length > DIRECTORY_COMMENT_MAX) return 'directory_comment_too_long';
  return null;
}

export type DirectoryAction = 'status' | 'lookup' | 'rate' | 'remove';

/** Message key for a failed directory request (data.json, messages.*). */
export function directoryErrorKey(status: number | undefined, action: DirectoryAction): string {
  switch (status) {
    case 400: return 'directory_invalid';
    case 403: return 'directory_forbidden';
    case 404: return action === 'remove' ? 'directory_no_rating' : 'generic_error';
    case 429: return action === 'lookup' ? 'directory_lookup_limit' : 'directory_wait';
    case 0:
    case 502:
    case 503:
    case 504: return 'directory_unavailable';
    default: return 'generic_error';
  }
}

/** Positive (4-5), neutral (3) or negative (1-2): colors of the score badges. */
export function scoreTone(score: number): 'positive' | 'neutral' | 'negative' {
  return score >= 4 ? 'positive' : score === 3 ? 'neutral' : 'negative';
}

/** Share of positive ratings among the shown ones, in percent (null without ratings). */
export function positiveShare(positive: number, total: number): number | null {
  return total > 0 ? Math.round(positive * 100 / total) : null;
}
