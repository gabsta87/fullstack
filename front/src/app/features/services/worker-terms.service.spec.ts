import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withXhr } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ModalController } from '@ionic/angular';
import { WorkerTermsService } from './worker-terms.service';
import { AuthService } from './auth.service';
import { environment } from '../../../environments/environment';
import { UserRole } from '../models/roles';

describe('WorkerTermsService', () => {
  let service: WorkerTermsService;
  let httpMock: HttpTestingController;
  let user: any;
  let modal: jasmine.SpyObj<ModalController>;

  beforeEach(() => {
    user = { id: 'w1', role: UserRole.WORKER, termsPending: true };
    modal = jasmine.createSpyObj('ModalController', ['create']);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withXhr()),
        provideHttpClientTesting(),
        { provide: ModalController, useValue: modal },
        { provide: AuthService, useValue: {
          getUser: () => user,
          setTermsPending: (pending: boolean) => user = { ...user, termsPending: pending },
        } },
      ],
    });
    service = TestBed.inject(WorkerTermsService);
    httpMock = TestBed.inject(HttpTestingController);
  });

  afterEach(() => httpMock.verify());

  it('is pending only for an advertiser who has not accepted the current terms', () => {
    expect(service.pending).toBeTrue();
    user = { ...user, termsPending: false };
    expect(service.pending).toBeFalse();
    user = { id: 'c1', role: UserRole.CLIENT, termsPending: true };
    expect(service.pending).toBeFalse();
  });

  it('accepts exactly the text shown (language and version), then is no longer pending', () => {
    service.accept({ key: 'WORKER_TERMS', language: 'de', version: 3, content: '…' }).subscribe();
    const req = httpMock.expectOne(`${environment.apiBase}/account/worker/terms`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ language: 'de', version: 3 });
    req.flush({ accepted: true, language: 'de', version: 3, acceptedAt: '2026-12-03T10:00:00Z' });
    expect(service.pending).toBeFalse();
  });

  it('stays pending when the server refuses an outdated version', () => {
    service.accept({ key: 'WORKER_TERMS', language: 'fr', version: 1, content: '…' }).subscribe({ error: () => {} });
    httpMock.expectOne(`${environment.apiBase}/account/worker/terms`).flush({}, { status: 409, statusText: 'Conflict' });
    expect(service.pending).toBeTrue();
  });

  it('shows nothing to an advertiser who already accepted', async () => {
    user = { ...user, termsPending: false };
    await service.showIfPending();
    httpMock.expectNone(() => true);
    expect(modal.create).not.toHaveBeenCalled();
  });
});
