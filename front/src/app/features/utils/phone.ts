import { parsePhoneNumberFromString } from 'libphonenumber-js/min';

/** Numbers typed without an international prefix are read as Swiss numbers when they are valid ones. */
const DEFAULT_COUNTRY = 'CH';
/** Mirror of PhoneNumbers (backend): what may be typed, and the digits of a number kept without a country. */
const TYPED = /^\+?[0-9 .\-/()]+$/;
const NATIONAL_DIGITS_MIN = 6;
const NATIONAL_DIGITS_MAX = 15;
const PHONE_INPUT_MAX = 32;

/**
 * How a number is read: with its international prefix (any country), Swiss (no prefix, valid in Switzerland),
 * or of an unknown country (no prefix, not Swiss: kept as typed, digits only).
 */
export type PhoneKind = 'international' | 'swiss' | 'unknown_country';

export interface ParsedPhone {
  /** Stored form: E.164 ("+41791234567"), or digits only for an unknown country ("015123456789"). */
  value: string;
  kind: PhoneKind;
}

/**
 * Same rules as PhoneNumbers (backend), which checks and normalizes the number again: every way of typing the
 * same number gives the same value. Null when it cannot be a phone number.
 */
export function parsePhone(input: string | null | undefined): ParsedPhone | null {
  const typed = input?.trim() ?? '';
  if (!typed || typed.length > PHONE_INPUT_MAX || !TYPED.test(typed)) return null;
  const digits = typed.replace(/[^0-9]/g, '');
  const international = typed.startsWith('+') || digits.startsWith('00');
  const parsed = parsePhoneNumberFromString(typed, DEFAULT_COUNTRY);
  if (parsed?.isValid()) return { value: parsed.number, kind: international ? 'international' : 'swiss' };
  if (international || digits.length < NATIONAL_DIGITS_MIN || digits.length > NATIONAL_DIGITS_MAX) return null;
  return { value: digits, kind: 'unknown_country' };
}

/** Message key (with its {phone} parameter) saying how a number without prefix is read; null when it has one. */
export function phoneReading(phone: ParsedPhone | null): { key: string; phone: string } | null {
  if (phone?.kind === 'swiss') return { key: 'phone_read_swiss', phone: formatPhone(phone.value) };
  if (phone?.kind === 'unknown_country') return { key: 'phone_read_unknown_country', phone: phone.value };
  return null;
}

/** Readable phone number: "+41791234567" → "+41 79 123 45 67". Unknown formats are returned unchanged. */
export function formatPhone(phone: string | null | undefined): string {
  if (!phone) return '';
  const parsed = parsePhoneNumberFromString(phone, DEFAULT_COUNTRY);
  return parsed?.isValid() ? parsed.formatInternational() : phone;
}

/**
 * Digits expected by wa.me links: international number without "+", spaces or leading zeros. Empty when the
 * country is unknown (a number kept without prefix): WhatsApp could not find it, so no link is shown.
 */
export function whatsappNumber(phone: string | null | undefined): string {
  if (!phone) return '';
  const parsed = parsePhoneNumberFromString(phone, DEFAULT_COUNTRY);
  return parsed?.isValid() ? parsed.number.replace('+', '') : '';
}
