import {contactErrorKey, typedCode} from './contact-change';

describe('contact-change', () => {
  const keys = new Set(['email_err_TAKEN', 'phone_err_WAIT', 'phone_err_COUNTRY', 'phone_err_generic']);
  const has = (key: string) => keys.has(key);

  it('uses the kind\'s own text, then the shared one about codes, then the generic one', () => {
    expect(contactErrorKey('email', 'TAKEN', has)).toBe('email_err_TAKEN');
    expect(contactErrorKey('email', 'WAIT', has)).toBe('phone_err_WAIT');
    expect(contactErrorKey('phone', 'COUNTRY', has)).toBe('phone_err_COUNTRY');
    expect(contactErrorKey('email', 'SOMETHING_NEW', has)).toBe('phone_err_generic');
    expect(contactErrorKey('phone', null, has)).toBe('phone_err_generic');
  });

  it('reads a 6-digit code, spaces allowed', () => {
    expect(typedCode(' 123 456 ')).toBe('123456');
    expect(typedCode('12345')).toBeNull();
    expect(typedCode('12a456')).toBeNull();
    expect(typedCode(null)).toBeNull();
  });
});
