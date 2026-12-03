import { AdminUser } from '../models/user.model';
import {
  EMPTY_USER_DATE_FILTER, filterUsersByDate,
  certificationNeedsAction, filterUsersByStatus, hasCertificationToOpen, isMinorUser, USER_STATUS_FILTERS
} from './admin-users';
import languageData from '../../../assets/lang/data.json';

function user(id: string, changes: Partial<AdminUser> = {}): AdminUser {
  return {
    id, username: id, email: `${id}@test.com`, role: 'WORKER', available: false, banned: false, locked: false,
    hidden: false, servicesId: [], geographicZone: null, profileIssues: [], ...changes
  } as AdminUser;
}

describe('admin users filters', () => {
  const minor = user('minor', { profileIssues: ['MINOR'] });
  const banned = user('banned', { banned: true, profileIssues: ['BANNED'] });
  const locked = user('locked', { locked: true });
  const hidden = user('hidden', { hidden: true });
  const incomplete = user('incomplete', { profileIssues: ['PHONE', 'HIDDEN'] });
  const pending = user('pending', { certificationStatus: 'PENDING_APPROVAL' });
  const rejected = user('rejected', { certificationStatus: 'REJECTED' });
  const client = user('client', { role: 'CLIENT', profileIssues: undefined });
  const all = [minor, banned, locked, hidden, incomplete, pending, rejected, client];
  const reported = new Set(['locked', 'unknown']);
  const ids = (filter: any) => filterUsersByStatus(all, filter, reported).map(u => u.id);

  it('keeps everyone without a status filter', () => {
    expect(ids(null).length).toBe(all.length);
  });

  it('selects each status', () => {
    expect(ids('MINOR')).toEqual(['minor']);
    expect(ids('REPORTED')).toEqual(['locked']);
    expect(ids('BANNED')).toEqual(['banned']);
    expect(ids('LOCKED')).toEqual(['locked']);
    expect(ids('HIDDEN')).toEqual(['hidden']);
    expect(ids('INCOMPLETE')).toEqual(['incomplete']);
    expect(ids('CERT_PENDING')).toEqual(['pending']);
    expect(ids('CERT_REJECTED')).toEqual(['rejected']);
  });

  it('marks minors and certifications waiting for an admin', () => {
    expect(isMinorUser(minor)).toBeTrue();
    expect(isMinorUser(client)).toBeFalse();
    expect(certificationNeedsAction(pending)).toBeTrue();
    expect(certificationNeedsAction(rejected)).toBeFalse();
  });

  it('links to a certification only when there is a photo to look at', () => {
    for (const status of ['PENDING_APPROVAL', 'CERTIFIED', 'REJECTED', 'NEEDS_REVISION']) {
      expect(hasCertificationToOpen(user('w', { certificationStatus: status }))).withContext(status).toBeTrue();
    }
    for (const status of [undefined, 'NOT_CERTIFIED', 'PENDING_PHOTO']) {
      expect(hasCertificationToOpen(user('w', { certificationStatus: status }))).withContext(String(status)).toBeFalse();
    }
    expect(hasCertificationToOpen(user('c', { role: 'CLIENT', certificationStatus: 'REJECTED' }))).toBeFalse();
  });

  it('has a label for every status in every language', () => {
    for (const [code, lang] of Object.entries(languageData as Record<string, any>)) {
      for (const status of USER_STATUS_FILTERS) {
        expect(lang.admin?.users_tab?.status_filter?.[status]).withContext(`${code}: ${status}`).toBeTruthy();
      }
      expect(lang.admin?.users_tab?.status_filter_placeholder).withContext(code).toBeTruthy();
      expect(lang.admin?.users_tab?.open_certification).withContext(code).toBeTruthy();
    }
  });

  it('searches a range of days on the chosen date (registration by default)', () => {
    const users = [
      user('old', { createdAt: '2026-01-10T08:00:00Z', birthdate: '1990-03-01' }),
      user('new', { createdAt: '2026-12-02T12:00:00Z', birthdate: '2000-07-15', certifiedAt: '2026-12-02T13:00:00' }),
    ];
    expect(filterUsersByDate(users, EMPTY_USER_DATE_FILTER).length).toBe(2);
    expect(filterUsersByDate(users, { ...EMPTY_USER_DATE_FILTER, from: '2026-12-01' }).map(u => u.id)).toEqual(['new']);
    expect(filterUsersByDate(users, { field: 'birthdate', from: null, to: '1995-12-31' }).map(u => u.id)).toEqual(['old']);
    expect(filterUsersByDate(users, { field: 'certifiedAt', from: '2026-01-01', to: null }).map(u => u.id)).toEqual(['new']);
  });
});
