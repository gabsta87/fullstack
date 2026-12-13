/** Phone directory (mirror of serv/.../dto/DirectoryDTO.java and common/DirectoryCategory.java). */

export const DIRECTORY_CATEGORIES = [
  'HYGIENE', 'NEGOTIATION', 'ODD_BEHAVIOUR', 'DANGEROUS', 'DRUGS_ALCOHOL',
  'THEFT', 'VIOLENCE', 'AGREEMENT_VIOLATED', 'HARASSMENT', 'OTHER',
] as const;

export type DirectoryCategory = typeof DIRECTORY_CATEGORIES[number];

/** Where the advertiser stands: access period and next possible rating. */
export interface DirectoryStatus {
  hasAccess: boolean;
  accessUntil: string | null;
  nextRatingAt: string | null;
  accessDaysPerRating: number;
  ratingIntervalMinutes: number;
}

export interface DirectoryReview {
  score: number;
  categories: DirectoryCategory[];
  comment: string | null;
  date: string;
}

export interface DirectoryMyRating extends DirectoryReview {
  hidden: boolean;
}

export interface DirectoryLookup {
  known: boolean;
  ratings: number;
  positive: number;
  neutral: number;
  negative: number;
  averageScore: number | null;
  categories: Partial<Record<DirectoryCategory, number>>;
  reviews: DirectoryReview[];
  mine: DirectoryMyRating | null;
}

export interface DirectoryRatingRequest {
  /** Stored form (normalizeDirectoryPhone): E.164, or digits only when the country is unknown. */
  phone: string;
  score: number;
  categories: DirectoryCategory[];
  comment: string | null;
}

/** The author of a rating, null when the account was deleted. */
export interface DirectoryAuthor {
  id: string;
  username: string | null;
  email: string | null;
  banned: boolean;
  locked: boolean;
}

export interface DirectoryAdminRating {
  id: number;
  entryId: number;
  /** E.164, or digits only when the country is unknown. */
  phone: string;
  author: DirectoryAuthor | null;
  score: number;
  categories: DirectoryCategory[];
  comment: string | null;
  createdAt: string;
  updatedAt: string;
  hidden: boolean;
  hiddenReason: string | null;
  hiddenAt: string | null;
}

/** Moderation list grouped by author (advertiser) or by number. */
export type DirectoryGroupBy = 'AUTHOR' | 'NUMBER';
/** Column the grouped list is sorted on (server side: the list is paged). */
export type DirectoryGroupSort = 'LAST' | 'RATINGS' | 'HIDDEN' | 'AVERAGE';

/** Ratings of one author (author set; null if the account was deleted) or of one number (entryId and phone set). */
export interface DirectoryAdminRatingGroup {
  author: DirectoryAuthor | null;
  entryId: number | null;
  phone: string | null;
  ratings: number;
  hidden: number;
  average: number | null;
  lastUpdate: string;
}

export interface DirectoryPage<T> {
  items: T[];
  total: number;
  page: number;
  size: number;
  /** Mean score of every rating matching the filters (all pages); null when none (moderation list). */
  average?: number | null;
}

export interface DirectoryRatingFilter {
  workerId?: string;
  entryId?: number;
  hidden?: boolean;
  /** Search: a phone number, "#12" (an entry), or part of an advertiser's pseudo or e-mail. */
  q?: string;
}
