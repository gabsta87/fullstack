/** Ready-made refusal reasons (translation keys), the same in the row buttons and in the review modals. */
export const PHOTO_REFUSAL_REASONS = ['cert_reason_identity', 'cert_reason_profile_photos', 'cert_reason_code_unreadable',
  'cert_reason_code_incorrect'];
export const AGE_REFUSAL_REASONS = ['age_review_reason_blurry', 'age_review_reason_no_document', 'age_review_reason_other_person',
  'age_review_reason_expired', 'age_review_reason_minor'];

/** Adds a ready-made reason after what is already written (never twice), within the length limit. */
export function appendReason(current: string, text: string, max: number): string {
  const base = current.trim();
  if (base.includes(text)) return base;
  const next = base ? `${base} ${text}` : text;
  return next.length > max ? base : next;
}
