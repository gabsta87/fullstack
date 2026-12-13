import {
  categoriesAllowed, directoryErrorKey, normalizeDirectoryPhone, parseDirectoryPhone, positiveShare,
  ratingFormError, scoreTone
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

    it('reads a number without prefix as Swiss when it is valid there, else keeps its digits (like the backend)', () => {
      expect(parseDirectoryPhone('079 123 45 67')).toEqual({ value: '+41791234567', kind: 'swiss' });
      expect(parseDirectoryPhone('06 12 34 56 78')).toEqual({ value: '+41612345678', kind: 'swiss' });
      expect(parseDirectoryPhone('+33 6 12 34 56 78')).toEqual({ value: '+33612345678', kind: 'international' });
      expect(parseDirectoryPhone('0033 6 12 34 56 78')).toEqual({ value: '+33612345678', kind: 'international' });
      expect(parseDirectoryPhone('0151 234 567 89')).toEqual({ value: '015123456789', kind: 'unknown_country' });
      expect(normalizeDirectoryPhone('0151.234.567.89')).toBe('015123456789');
      for (const typed of ['12345', '0612345678901234', '06 12 34 56 7a', '+33 06', '0033 1']) {
        expect(parseDirectoryPhone(typed)).withContext(typed).toBeNull();
      }
    });

    it('refuses empty, too short and nonsense input', () => {
      for (const typed of [null, undefined, '', '   ', '123', 'abc', '+41 12', '+999 123456789']) {
        expect(normalizeDirectoryPhone(typed as any)).withContext(String(typed)).toBeNull();
      }
    });
  });

  describe('rating form', () => {
    it('allows reasons only for ratings of 3 or less', () => {
      expect(categoriesAllowed(null)).toBeFalse();
      expect(categoriesAllowed(1)).toBeTrue();
      expect(categoriesAllowed(3)).toBeTrue();
      expect(categoriesAllowed(4)).toBeFalse();
    });

    it('applies the same rules as the backend', () => {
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
