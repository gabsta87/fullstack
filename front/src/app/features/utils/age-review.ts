/** Helpers of the admin age review: image adjustments and the birthdate check. */

export interface ImageAdjust {
  zoom: number;
  rotation: number;
  /** Offset of a zoomed image moved with the mouse or a finger, in pixels. */
  x: number;
  y: number;
  /** Percentages, 100 = unchanged. */
  brightness: number;
  contrast: number;
}

export const NEUTRAL_ADJUST: ImageAdjust = {zoom: 1, rotation: 0, x: 0, y: 0, brightness: 100, contrast: 100};

/** CSS of an adjusted image (nothing is changed in the file itself). */
export function imageStyle(a: ImageAdjust): Record<string, string> {
  return {
    transform: `translate(${a.x}px, ${a.y}px) rotate(${a.rotation}deg) scale(${a.zoom})`,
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

export const MIN_ZOOM = 1;
export const MAX_ZOOM = 6;

/** New zoom after a step; back to 1 the image is centred again. */
export function zoomBy(a: ImageAdjust, step: number): ImageAdjust {
  const zoom = Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, Math.round((a.zoom + step) * 10) / 10));
  return zoom === 1 ? {...a, zoom, x: 0, y: 0} : {...a, zoom};
}

/** Moves a zoomed image, without letting it leave the frame entirely (frame size in pixels). */
export function panBy(a: ImageAdjust, dx: number, dy: number, frameWidth: number, frameHeight: number): ImageAdjust {
  if (a.zoom <= 1) return a;
  const maxX = (frameWidth * (a.zoom - 1)) / 2 + frameWidth / 4;
  const maxY = (frameHeight * (a.zoom - 1)) / 2 + frameHeight / 4;
  const clamp = (v: number, m: number) => Math.max(-m, Math.min(m, v));
  return {...a, x: clamp(a.x + dx, maxX), y: clamp(a.y + dy, maxY)};
}
