import { ConfigGroup } from '../models/common.model';
import { configChanged, configPayload, keepsSecret } from './site-config-form';

describe('site-config-form', () => {
  const mail: ConfigGroup = {
    group: 'MAIL', custom: true, secrets: { MAIL_PASSWORD: true },
    values: { MAIL_HOST: 'smtp.a.com', MAIL_PORT: '587', MAIL_SECURITY: 'STARTTLS', MAIL_USERNAME: 'u', MAIL_SENDER: 'a@a.com' },
  };
  const sms: ConfigGroup = {
    group: 'SMS', custom: true, secrets: { ASPSMS_PASSWORD: true },
    values: { SMS_PROVIDER: 'aspsms', SMS_SENDER: 'Venus', ASPSMS_USERKEY: 'KEY1' },
  };

  it('keeps the stored password for the same account only', () => {
    expect(keepsSecret(mail, { ...mail.values, MAIL_SENDER: 'b@a.com' })).toBeTrue();
    for (const [key, value] of [['MAIL_HOST', 'smtp.b.com'], ['MAIL_PORT', '465'], ['MAIL_USERNAME', 'v']]) {
      expect(keepsSecret(mail, { ...mail.values, [key]: value })).toBeFalse();
    }
    expect(keepsSecret({ ...mail, secrets: { MAIL_PASSWORD: false } }, mail.values)).toBeFalse();
    expect(keepsSecret(sms, { ...sms.values, ASPSMS_USERKEY: 'KEY2' })).toBeFalse();
  });

  it('detects changes, typed passwords included', () => {
    expect(configChanged(mail, { ...mail.values, MAIL_PASSWORD: '' })).toBeFalse();
    expect(configChanged(mail, { ...mail.values, MAIL_PASSWORD: 'x' })).toBeTrue();
    expect(configChanged(mail, { ...mail.values, MAIL_PORT: '465', MAIL_PASSWORD: '' })).toBeTrue();
  });

  it('sends the stored account when the SMS are turned off', () => {
    const draft = { ...sms.values, SMS_PROVIDER: 'none', ASPSMS_USERKEY: 'half typ', ASPSMS_PASSWORD: 'x' };
    expect(configPayload(sms, draft)).toEqual({ SMS_PROVIDER: 'none', SMS_SENDER: 'Venus', ASPSMS_USERKEY: 'KEY1' });
  });
});
