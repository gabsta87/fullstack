import {byKeyAndLanguage, draftProblem, legalKeys} from './legal-texts';
import {AdminLegalText} from '../models/admin-legal.model';
import {InputLimits} from './input-limits';

describe('legal texts tab', () => {
  const text = (key: string, language: string, version = 1): AdminLegalText =>
    ({key, language, version, publishedAt: '2026-12-08T10:00:00', authorName: null, minorChange: false, content: key + language});

  it('groups the current versions by text and language', () => {
    const table = byKeyAndLanguage([text('ADULT_NOTICE', 'fr', 2), text('ADULT_NOTICE', 'en'), text('WORKER_TERMS', 'fr')]);
    expect(Object.keys(table).sort()).toEqual(['ADULT_NOTICE', 'WORKER_TERMS']);
    expect(table['ADULT_NOTICE']['fr'].version).toBe(2);
    expect(table['WORKER_TERMS']['en']).toBeUndefined();
  });

  it('lists the known texts first, then the others', () => {
    expect(legalKeys([text('PRIVACY', 'fr'), text('ADULT_NOTICE', 'fr'), text('WORKER_TERMS', 'fr'), text('COOKIES', 'en')]))
      .toEqual(['WORKER_TERMS', 'ADULT_NOTICE', 'COOKIES', 'PRIVACY']);
    expect(legalKeys([text('ADULT_NOTICE', 'fr')])).toEqual(['ADULT_NOTICE']);
  });

  it('refuses an empty, too long or unchanged draft', () => {
    expect(draftProblem('  \n', 'a')).toBe('empty');
    expect(draftProblem('x'.repeat(InputLimits.LEGAL_CONTENT_MAX + 1), 'a')).toBe('too_long');
    expect(draftProblem('same', 'same')).toBe('unchanged');
    expect(draftProblem('new', 'same')).toBeNull();
    expect(draftProblem('first', null)).toBeNull();
  });
});
