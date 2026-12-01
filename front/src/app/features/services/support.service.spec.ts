import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { BehaviorSubject, Subject } from 'rxjs';
import { environment } from '../../../environments/environment';
import { AuthService } from './auth.service';
import { SupportService } from './support.service';

describe('SupportService', () => {
  const base = `${environment.apiBase}/account/support`;
  let httpMock: HttpTestingController;
  let auth: { isAuthenticated$: BehaviorSubject<boolean>; supportUpdates$: Subject<number>; role: string | null; getUser(): any };

  function setup(role: string | null, authenticated: boolean): SupportService {
    auth = {
      isAuthenticated$: new BehaviorSubject<boolean>(authenticated),
      supportUpdates$: new Subject<number>(),
      role,
      getUser() { return this.role ? { role: this.role } : null; },
    };
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withXhr()), provideHttpClientTesting(), { provide: AuthService, useValue: auth }],
    });
    httpMock = TestBed.inject(HttpTestingController);
    return TestBed.inject(SupportService);
  }

  afterEach(() => httpMock.verify());

  it('only visitors and advertisers write to the admins', () => {
    setup(null, false);
    expect(SupportService.canWrite('CLIENT')).toBeTrue();
    expect(SupportService.canWrite('WORKER')).toBeTrue();
    expect(SupportService.canWrite('ADMIN')).toBeFalse();
    expect(SupportService.canWrite('SUPER_ADMIN')).toBeFalse();
    expect(SupportService.canWrite(null)).toBeFalse();
  });

  it('loads the unread replies of a logged-in visitor', () => {
    const service = setup('CLIENT', true);
    let unread = -1;
    service.unreadCount$.subscribe(n => unread = n);
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 2 });
    expect(unread).toBe(2);
  });

  it('never calls the support API for an admin or a logged-out visitor', () => {
    setup('ADMIN', true);
    httpMock.expectNone(`${base}/unread-count`);
    auth.isAuthenticated$.next(false);
    httpMock.expectNone(`${base}/unread-count`);
  });

  it('a live admin reply refreshes the counter and tells the open page', () => {
    const service = setup('WORKER', true);
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 0 });
    const changed: number[] = [];
    service.ticketChanged$.subscribe(id => changed.push(id));

    auth.supportUpdates$.next(7);
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 1 });
    expect(changed).toEqual([7]);
  });

  it('logging out resets the counter', () => {
    const service = setup('CLIENT', true);
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 3 });
    let unread = -1;
    service.unreadCount$.subscribe(n => unread = n);
    auth.isAuthenticated$.next(false);
    expect(unread).toBe(0);
  });

  it('opens a ticket, replies and marks it as read on the right URLs', () => {
    const service = setup('CLIENT', true);
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 0 });

    service.open('Subject', 'Message').subscribe();
    const open = httpMock.expectOne(`${base}/tickets`);
    expect(open.request.method).toBe('POST');
    expect(open.request.body).toEqual({ subject: 'Subject', message: 'Message' });
    open.flush({});

    service.reply(4, 'Thanks').subscribe();
    const reply = httpMock.expectOne(`${base}/tickets/4/messages`);
    expect(reply.request.body).toEqual({ content: 'Thanks' });
    reply.flush({});

    service.markRead(4).subscribe();
    httpMock.expectOne(`${base}/tickets/4/read`).flush(null, { status: 204, statusText: 'No Content' });
    httpMock.expectOne(`${base}/unread-count`).flush({ count: 0 }); // badge updated after reading
  });
});
