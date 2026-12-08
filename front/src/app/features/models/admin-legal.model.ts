/** A version of a legal text, as the admins see it (legal texts tab). */
export interface AdminLegalText {
  key: string;
  /** Site language code, lower case: fr, en, de, es, pt, it, ru, ua, ar. */
  language: string;
  version: number;
  publishedAt: string;
  /** Pseudonym of the admin who published it; null for the texts shipped with the site or a deleted admin. */
  authorName: string | null;
  /** A correction published without asking again for an acceptance. */
  minorChange: boolean;
  content: string;
}
