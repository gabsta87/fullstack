import { ConfigGroup } from '../models/common.model';

/** The passwords of the configuration: typed, never shown. */
export const CONFIG_SECRETS = ['MAIL_PASSWORD', 'ASPSMS_PASSWORD'];

/** Values that identify the account a password belongs to. */
const ACCOUNT: Record<string, string[]> = {
  MAIL: ['MAIL_HOST', 'MAIL_PORT', 'MAIL_SECURITY', 'MAIL_USERNAME'],
  SMS: ['ASPSMS_USERKEY'],
  SITE: [],
};

/**
 * True when the stored password can stay (field left empty): same account on the same server. The backend applies the
 * same rule, so that a stored password is never sent to another server.
 */
export function keepsSecret(group: ConfigGroup, draft: Record<string, string>): boolean {
  return Object.values(group.secrets).some(Boolean)
    && ACCOUNT[group.group].every(key => (draft[key] ?? '').trim() === group.values[key]);
}

/** What is sent: the whole group. Without an SMS provider its hidden fields keep their stored values. */
export function configPayload(group: ConfigGroup, draft: Record<string, string>): Record<string, string> {
  if (group.group === 'SMS' && draft['SMS_PROVIDER'] === 'none') {
    return { ...group.values, SMS_PROVIDER: 'none', SMS_SENDER: draft['SMS_SENDER'] ?? '' };
  }
  return { ...draft };
}

/** Something differs from what is stored, or a password was typed. */
export function configChanged(group: ConfigGroup, draft: Record<string, string>): boolean {
  return Object.entries(configPayload(group, draft)).some(([key, value]) =>
    key in group.secrets ? value !== '' : value !== group.values[key]);
}
