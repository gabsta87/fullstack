import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { AdminService } from './admin-service';
import { AuthService } from './auth.service';
import { environment } from '../../../environments/environment';
import { FakeEventSource } from '../../../testing/fake-event-source';
import { BehaviorSubject, of } from 'rxjs';
import { fakeAsync, tick } from '@angular/core/testing';
import { UserRole } from '../models/roles';
import { hasAdminRight } from '../utils/admin-rights';

describe('AdminService.loadCertificationPhoto', () => {
  let service: AdminService;
  let httpMock: HttpTestingController;
  let restore: () => void;

  beforeEach(() => {
    restore = FakeEventSource.install();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { isAuthenticated$: of(true), getUser: () => null, hasRight: () => false } },
      ],
    });
    service = TestBed.inject(AdminService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    httpMock.verify();
    restore();
  });

  it('downloads private photos through the API and returns an object URL', async () => {
    const url = '/admin/certification-photos/w1/0f8fad5b-d9cb-469f-a165-70867728950e.jpg';
    const promise = service.loadCertificationPhoto(url);
    const req = httpMock.expectOne(`${environment.apiBase}${url}`);
    expect(req.request.responseType).toBe('blob');
    req.flush(new Blob(['x'], { type: 'image/jpeg' }));
    const result = await promise;
    expect(result.startsWith('blob:')).toBeTrue();
    URL.revokeObjectURL(result);
  });

  it('returns legacy public URLs untouched and empty for missing photos', async () => {
    expect(await service.loadCertificationPhoto('/media/w1/certification/a.jpg')).toBe('/media/w1/certification/a.jpg');
    expect(await service.loadCertificationPhoto(null)).toBe('');
    httpMock.expectNone(() => true);
  });
});

describe('AdminService live updates (SSE)', () => {
  let service: AdminService;
  let httpMock: HttpTestingController;
  let restore: () => void;
  let auth$: BehaviorSubject<boolean>;
  let user: any;
  let reloadAccount: jasmine.Spy;
  const api = `${environment.apiBase}/admin`;

  beforeEach(() => {
    restore = FakeEventSource.install();
    localStorage.setItem('auth_token', 'admin-token');
    auth$ = new BehaviorSubject<boolean>(true);
    user = { id: 'me', role: UserRole.ADMIN, rights: ['MODERATION'] };
    reloadAccount = jasmine.createSpy('reloadAccount');
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { isAuthenticated$: auth$, getUser: () => user,
          get isActiveAdmin() {
            return (user?.role === UserRole.ADMIN || user?.role === UserRole.SUPER_ADMIN) && !user?.pseudonymMissing;
          },
          hasRight: (right: string) => hasAdminRight(user, right as any), reloadAccount } },
      ],
    });
    service = TestBed.inject(AdminService);
    httpMock = TestBed.inject(HttpTestingController);
    // An admin login loads the "to handle" counters (header and tab badges)
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(0, 0, 0));
  });

  afterEach(() => {
    httpMock.verify();
    restore();
    localStorage.removeItem('auth_token');
  });

  function counts(messages: number, certifications: number, reports: number) {
    return { messages, certifications, reports, minors: 0, comments: 0, ageCertifications: 0, total: messages + certifications + reports };
  }

  it('reloads the own account when another admin changed our rights, and tells the team table', () => {
    let teamChanges = 0;
    service.adminsChanged$.subscribe(() => teamChanges++);
    const stream = FakeEventSource.instances[0];
    stream.emit('ADMINS_UPDATED', 'someone-else');
    expect(reloadAccount).not.toHaveBeenCalled();
    stream.emit('ADMINS_UPDATED', 'me');
    expect(reloadAccount).toHaveBeenCalledTimes(1);
    expect(teamChanges).toBe(2);
  });

  it('asks no pending counts without the moderation right (no badges)', () => {
    user = { id: 'me', role: UserRole.ADMIN, rights: ['SITE'] };
    service.refreshPendingCounts();
    httpMock.expectNone(`${api}/pending-counts`);
  });

  it('reloads the users once when other admins change accounts, and the audit log on any action', fakeAsync(() => {
    const seen: number[] = [];
    service.users$.subscribe(users => seen.push(users.length));
    service.auditLogs$.subscribe();
    httpMock.expectOne(`${api}/users`).flush([{}]);
    httpMock.expectOne(`${api}/logs`).flush([]);

    const stream = FakeEventSource.instances[0];
    stream.emit('USERS_UPDATED', 'a');
    stream.emit('USERS_UPDATED', 'b');
    stream.emit('CERTIFICATION_UPDATED', 1);
    stream.emit('AUDIT_LOG_UPDATED', 'BAN');
    tick(1000);
    httpMock.expectOne(`${api}/users`).flush([{}, {}]);
    httpMock.expectOne(`${api}/logs`).flush([]);
    httpMock.match(`${api}/certification-requests`).forEach(r => r.flush([]));
    // A certification changed (at once), accounts changed (once for the burst: minors are counted)
    const pending = httpMock.match(`${api}/pending-counts`);
    expect(pending.length).toBe(2);
    pending.forEach(r => r.flush(counts(0, 0, 0)));
    expect(seen).toEqual([1, 2]);
  }));

  it('reopens the stream after a logout and a new admin login', () => {
    expect(FakeEventSource.instances.length).toBe(1);
    auth$.next(false);
    expect(FakeEventSource.instances[0].closed).toBeTrue();
    auth$.next(true);
    expect(FakeEventSource.instances.length).toBe(2);
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(0, 0, 0));
  });

  it('never opens the admin stream for another role', () => {
    auth$.next(false);
    user = { role: UserRole.WORKER };
    auth$.next(true);
    expect(FakeEventSource.instances.length).toBe(1);
    httpMock.expectNone(`${api}/pending-counts`); // nor the admin counters
  });

  it('waits for the pseudonym before opening the admin stream', () => {
    auth$.next(false);
    user = { id: 'me', role: UserRole.ADMIN, rights: ['MODERATION'], pseudonymMissing: true };
    auth$.next(true);
    expect(FakeEventSource.instances.length).toBe(1);
    httpMock.expectNone(`${api}/pending-counts`);
  });

  it('keeps the "to handle" counters live: messages, certifications and reports', () => {
    let latest: any = null;
    service.pendingCounts$.subscribe(c => latest = c);
    const changedTickets: number[] = [];
    service.supportChanged$.subscribe(id => changedTickets.push(id));
    const stream = FakeEventSource.instances[0];

    stream.emit('SUPPORT_UPDATED', 12);
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(1, 0, 0));
    expect(latest.total).toBe(1);
    expect(changedTickets).toEqual([12]); // the inbox reloads

    stream.emit('REPORT_UPDATED', 3);
    httpMock.match(`${api}/reports-summary`).forEach(r => r.flush([])); // only loaded while displayed
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(1, 0, 2));
    expect(latest.reports).toBe(2);

    stream.emit('CERTIFICATION_UPDATED', 5);
    httpMock.match(`${api}/certification-requests`).forEach(r => r.flush([]));
    httpMock.match(`${api}/users`).forEach(r => r.flush([]));
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(1, 1, 2));
    expect(latest).toEqual(counts(1, 1, 2));
  });

  it('logging out clears the counters', () => {
    let latest: any = null;
    service.pendingCounts$.subscribe(c => latest = c);
    FakeEventSource.instances[0].emit('SUPPORT_UPDATED', 1);
    httpMock.expectOne(`${api}/pending-counts`).flush(counts(4, 0, 0));
    auth$.next(false);
    expect(latest.total).toBe(0);
  });
});
