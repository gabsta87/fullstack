import { parsePhoneNumberFromString } from 'libphonenumber-js/min';
import { DirectoryCategory } from '../models/directory.model';

/** Same default as utils/phone.ts: numbers typed without an international prefix are read as Swiss numbers. */
const DEFAULT_COUNTRY = 'CH';

/** Mirror of InputLimits.DIRECTORY_COMMENT_MAX (backend). */
export const DIRECTORY_COMMENT_MAX = 1000;
export const DIRECTORY_HIDE_REASON_MAX = 500;

/**
 * The number in E.164 form ("+41791234567"), or null when it is not a valid phone number.
 * Every way of typing the same number gives the same string, hence the same hash.
 */
export function normalizeDirectoryPhone(input: string | null | undefined): string | null {
  if (!input?.trim()) return null;
  const parsed = parsePhoneNumberFromString(input.trim(), DEFAULT_COUNTRY);
  return parsed?.isValid() ? parsed.number : null;
}

/** Lowercase hex SHA-256 of a text (64 characters), as expected by the backend (PHONE_HASH_PATTERN). */
export async function sha256Hex(text: string): Promise<string> {
  const digest = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text));
  return Array.from(new Uint8Array(digest), b => b.toString(16).padStart(2, '0')).join('');
}

/** The only thing sent about a number: the hash of its E.164 form. The number itself never leaves the browser. */
export async function directoryPhoneHash(e164: string): Promise<string> {
  return sha256Hex(e164);
}

/** Reasons are only for ratings of 3 or less (same rule as the directory service). */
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

/** Mirror of InputLimits.DIRECTORY_PAIRING_CODE_PATTERN: 12 letters or digits; dashes, spaces and case do not matter. */
export function pairingCodeValid(code: string | null | undefined): boolean {
  const value = code ?? '';
  return value.length <= 32 && /^[ -]*([A-Za-z0-9][ -]*){12}$/.test(value);
}

/** Message key for a failed pairing or key renewal (data.json, messages.*). */
export function pairingErrorKey(status: number | undefined): string {
  switch (status) {
    case 400: return 'admin_directory_pair_invalid';
    case 403: return 'admin_directory_config_forbidden';
    case 409: return 'admin_directory_pair_conflict';
    case 410: return 'admin_directory_pair_expired';
    case 422: return 'admin_directory_pair_wrong_code';
    case 429: return 'admin_directory_pair_too_many';
    case 0:
    case 502:
    case 503:
    case 504: return 'admin_directory_pair_unreachable';
    default: return 'admin_request_error';
  }
}
