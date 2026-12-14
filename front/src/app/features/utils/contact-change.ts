/** What is changed with a code: the account's email address, or the advertiser's mobile number. */
export type ContactKind = 'email' | 'phone';

/**
 * Message key explaining a refusal of the server ({reason} of the answer): the kind's own text when there is one
 * ("email_err_TAKEN"), otherwise the shared text about codes, written for the phone first ("phone_err_WAIT").
 */
export function contactErrorKey(kind: ContactKind, reason: string | null, has: (key: string) => boolean): string {
  if (!reason) return 'phone_err_generic';
  const own = `${kind}_err_${reason}`;
  if (has(own)) return own;
  const shared = `phone_err_${reason}`;
  return has(shared) ? shared : 'phone_err_generic';
}

/** The code typed, without spaces, when it has its 6 digits; null otherwise. */
export function typedCode(value: string | null | undefined): string | null {
  const code = (value ?? '').replace(/\s/g, '');
  return /^\d{6}$/.test(code) ? code : null;
}
