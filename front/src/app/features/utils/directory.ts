import { parsePhone } from './phone';
import { DirectoryCategory } from '../models/directory.model';

/** Mirror of InputLimits.DIRECTORY_COMMENT_MAX (backend). */
export const DIRECTORY_COMMENT_MAX = 1000;
export const DIRECTORY_HIDE_REASON_MAX = 500;

/** Directory numbers follow the common rule of utils/phone.ts (same as the backend's PhoneNumbers). */
export const parseDirectoryPhone = parsePhone;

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
