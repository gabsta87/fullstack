import {
  categoriesAllowed, directoryErrorKey, pairingCodeValid, pairingErrorKey, directoryPhoneHash, normalizeDirectoryPhone, positiveShare,
  ratingFormError, scoreTone, sha256Hex
} from './directory';
import languageData from '../../../assets/lang/data.json';

describe('directory utils', () => {

  describe('normalizeDirectoryPhone', () => {
    it('gives the same E.164 number for every way of typing it', () => {
      for (const typed of ['+41 79 123 45 67', '+41791234567', '079 123 45 67', '0791234567', ' 079-123-45-67 ', '0041 79 123 45 67']) {
        expect(normalizeDirectoryPhone(typed)).withContext(typed).toBe('+41791234567');
      }
    });

    it('keeps foreign numbers typed with their prefix', () => {
      expect(normalizeDirectoryPhone('+33 6 12 34 56 78')).toBe('+33612345678');
    });

    it('refuses empty, too short and nonsense input', () => {
      for (const typed of [null, undefined, '', '   ', '123', 'abc', '+41 12', '+999 123456789']) {
        expect(normalizeDirectoryPhone(typed as any)).withContext(String(typed)).toBeNull();
      }
    });
  });

  describe('hash', () => {
    it('is the lowercase hex SHA-256 expected by the backend', async () => {
      // Known vector: SHA-256("abc")
      expect(await sha256Hex('abc')).toBe('ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad');
      const hash = await directoryPhoneHash('+41791234567');
      expect(hash).toMatch(/^[0-9a-f]{64}$/);
    });

    it('is identical for the same number typed differently, different for another number', async () => {
      const a = await directoryPhoneHash(normalizeDirectoryPhone('079 123 45 67')!);
      const b = await directoryPhoneHash(normalizeDirectoryPhone('+41791234567')!);
      const c = await directoryPhoneHash(normalizeDirectoryPhone('+41791234568')!);
      expect(a).toBe(b);
      expect(a).not.toBe(c);
    });
  });

  describe('rating form', () => {
    it('allows reasons only for ratings of 3 or less', () => {
      expect(categoriesAllowed(null)).toBeFalse();
      expect(categoriesAllowed(1)).toBeTrue();
      expect(categoriesAllowed(3)).toBeTrue();
      expect(categoriesAllowed(4)).toBeFalse();
    });

    it('applies the same rules as the directory service', () => {
      expect(ratingFormError(null, [], '')).toBe('directory_score_required');
      expect(ratingFormError(0, [], '')).toBe('directory_score_required');
      expect(ratingFormError(6, [], '')).toBe('directory_score_required');
      expect(ratingFormError(5, ['HYGIENE'], '')).toBe('directory_reasons_low_scores');
      expect(ratingFormError(2, ['OTHER'], '   ')).toBe('directory_other_needs_comment');
      expect(ratingFormError(2, [], 'x'.repeat(1001))).toBe('directory_comment_too_long');
      expect(ratingFormError(2, ['OTHER', 'THEFT'], 'took my phone')).toBeNull();
      expect(ratingFormError(5, [], '')).toBeNull();
    });
  });

  it('maps errors to messages', () => {
    expect(directoryErrorKey(403, 'lookup')).toBe('directory_forbidden');
    expect(directoryErrorKey(429, 'lookup')).toBe('directory_lookup_limit');
    expect(directoryErrorKey(429, 'rate')).toBe('directory_wait');
    expect(directoryErrorKey(404, 'remove')).toBe('directory_no_rating');
    expect(directoryErrorKey(503, 'status')).toBe('directory_unavailable');
    expect(directoryErrorKey(0, 'lookup')).toBe('directory_unavailable');
    expect(directoryErrorKey(500, 'rate')).toBe('generic_error');
  });

  it('classifies scores and computes the positive share', () => {
    expect([1, 2, 3, 4, 5].map(scoreTone)).toEqual(['negative', 'negative', 'neutral', 'positive', 'positive']);
    expect(positiveShare(0, 0)).toBeNull();
    expect(positiveShare(2, 3)).toBe(67);
  });

  it('checks pairing codes like the backend', () => {
    for (const code of ['ABCD-EFGH-JKMN', 'abcdefghjkmn', ' ABCD EFGH JKMN ', 'A-B-C-D-E-F-G-H-J-K-M-N']) {
      expect(pairingCodeValid(code)).withContext(code).toBeTrue();
    }
    for (const code of ['', null, 'ABCD-EFGH-JKM', 'ABCD-EFGH-JKMNP', 'ABCD_EFGH_JKMN', 'ABCD-EFGH-JKM!', 'ABCD-EFGH-JKMN' + '-'.repeat(20)]) {
      expect(pairingCodeValid(code as any)).withContext(String(code)).toBeFalse();
    }
  });

  it('maps pairing errors to messages', () => {
    expect(pairingErrorKey(410)).toBe('admin_directory_pair_expired');
    expect(pairingErrorKey(422)).toBe('admin_directory_pair_wrong_code');
    expect(pairingErrorKey(409)).toBe('admin_directory_pair_conflict');
    expect(pairingErrorKey(429)).toBe('admin_directory_pair_too_many');
    expect(pairingErrorKey(503)).toBe('admin_directory_pair_unreachable');
    expect(pairingErrorKey(500)).toBe('admin_request_error');
  });

  it('has every directory text in every language', () => {
    const languages = languageData as Record<string, any>;
    const reference = languages['en'];
    const keysOf = (o: any, prefix = ''): string[] => Object.entries(o ?? {}).flatMap(([k, v]) =>
      v && typeof v === 'object' ? keysOf(v, `${prefix}${k}.`) : [`${prefix}${k}`]);
    const expected = [
      ...keysOf(reference.directory, 'directory.'),
      ...keysOf(reference.admin.directory, 'admin.directory.'),
      ...Object.keys(reference.messages).filter(k => k.includes('directory')).map(k => `messages.${k}`),
      ...Object.keys(reference.admin.settings).filter(k => k.startsWith('DIRECTORY_') || k.startsWith('unit_')).map(k => `admin.settings.${k}`),
      'profile_management.tabs.directory', 'admin.tabs.directory',
    ];
    for (const [code, lang] of Object.entries(languages)) {
      const present = new Set(keysOf(lang));
      for (const key of expected) {
        expect(present.has(key)).withContext(`${code}: ${key}`).toBeTrue();
      }
    }
  });
});
