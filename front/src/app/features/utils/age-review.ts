/** Helpers of the admin age review: image adjustments and the birthdate check. */

export interface ImageAdjust {
  zoom: number;
  rotation: number;
  /** Percentages, 100 = unchanged. */
  brightness: number;
  contrast: number;
}

export const NEUTRAL_ADJUST: ImageAdjust = {zoom: 1, rotation: 0, brightness: 100, contrast: 100};

/** CSS of an adjusted image (nothing is changed in the file itself). */
export function imageStyle(a: ImageAdjust): Record<string, string> {
  return {
    transform: `rotate(${a.rotation}deg) scale(${a.zoom})`,
    filter: `brightness(${a.brightness}%) contrast(${a.contrast}%)`
  };
}

const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** Age in whole years on the given day (both yyyy-MM-dd), or null for an invalid date. */
export function ageOn(birthdate: string, today: string): number | null {
  if (!ISO_DATE.test(birthdate) || !ISO_DATE.test(today)) return null;
  const [by, bm, bd] = birthdate.split('-').map(Number);
  const [ty, tm, td] = today.split('-').map(Number);
  const date = new Date(Date.UTC(by, bm - 1, bd));
  if (date.getUTCMonth() !== bm - 1 || date.getUTCDate() !== bd) return null; // 2001-02-30
  let age = ty - by;
  if (tm < bm || (tm === bm && td < bd)) age--;
  return age;
}

export interface BirthdateCheck {
  /** Age given by the date read on the document (null while empty or invalid). */
  age: number | null;
  state: 'empty' | 'invalid' | 'minor' | 'different' | 'same';
  canApprove: boolean;
}

/** What the birthdate typed by the admin means, compared with the one the advertiser declared. */
export function birthdateCheck(documentBirthdate: string, declared: string | null, today: string): BirthdateCheck {
  if (!documentBirthdate) return {age: null, state: 'empty', canApprove: false};
  const age = ageOn(documentBirthdate, today);
  if (age === null || age < 0 || age > 120 || documentBirthdate > today) return {age: null, state: 'invalid', canApprove: false};
  if (age < 18) return {age, state: 'minor', canApprove: false};
  if (declared && declared !== documentBirthdate) return {age, state: 'different', canApprove: true};
  return {age, state: 'same', canApprove: true};
}
