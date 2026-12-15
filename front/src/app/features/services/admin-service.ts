import {Injectable, NgZone} from '@angular/core';
import {HttpClient, HttpParams} from '@angular/common/http';
import {BehaviorSubject, firstValueFrom, Observable, Subject} from 'rxjs';
import {auditTime, shareReplay, startWith, switchMap, tap} from 'rxjs/operators';
import {environment} from "../../../environments/environment";
import {AdminUser, TeamAdmin, WorkerPrivateProfile} from "../models/user.model";
import {GeographicZoneWithParent} from "../models/filter.model";
import {AdminLog, AdminSetting, ConfigGroupName, SiteConfig, AgeVerificationRequest, CertificationRequest, IdentityDocumentSet, Service} from "../models/common.model";
import {AuthService} from "./auth.service";
import {AdminRight} from "../models/roles";
import {AdminWorkerReport, FlaggedComment} from "../models/items.model";
import {AdminSupportTicket, AdminSupportTicketDetail, NO_PENDING, PendingCounts, TicketFilter} from "../models/support.model";

@Injectable({
  providedIn: 'root'
})
export class AdminService {
  private apiUrl = `${environment.apiBase}/admin`;

  /** Certification photos are private API resources (see backend AdminController). */
  static readonly PRIVATE_PHOTO_PREFIX = '/admin/certification-photos/';
  /** Age verification images (identity document, selfie): private too, deleted once decided. */
  static readonly AGE_DOCUMENT_PREFIX = '/admin/age-documents/';

  /**
   * Returns a displayable URL for a certification photo. Private photos are downloaded with the
   * admin token and exposed as an object URL (to release with URL.revokeObjectURL).
   */
  async loadCertificationPhoto(url: string | null | undefined): Promise<string> {
    if (!url) return '';
    if (!url.startsWith(AdminService.PRIVATE_PHOTO_PREFIX) && !url.startsWith(AdminService.AGE_DOCUMENT_PREFIX)) {
      return url; // legacy public URL
    }
    const blob = await firstValueFrom(this.http.get(`${environment.apiBase}${url}`, { responseType: 'blob' }));
    return URL.createObjectURL(blob);
  }
  private adminEventSource: EventSource | null = null;

  /** Id of a worker that just changed (by an admin or by themself): an admin viewing that profile reloads it. */
  readonly workerChanged$ = new Subject<string>();

  private emitWorkerChanged(event: MessageEvent) {
    const id = String(event.data ?? '').replace(/^"|"$/g, '');
    if (id) this.zone.run(() => this.workerChanged$.next(id));
  }

  private pendingCountsSubject = new BehaviorSubject<PendingCounts>(NO_PENDING);
  /** Messages, certifications and reports waiting for an admin (header and dashboard badges), kept live. */
  readonly pendingCounts$ = this.pendingCountsSubject.asObservable();

  /** Id of a support ticket that changed (new message, reply, closed, reopened): the inbox reloads. */
  readonly supportChanged$ = new Subject<number>();

  private usersRefresh$ = new Subject<void>();
  /** Account changes come in bursts (bans, deletions, minors): the counters are reloaded once per burst. */
  private pendingCountsBurst$ = new Subject<void>();
  private certificationRefresh$ = new BehaviorSubject<void>(undefined);
  private servicesRefresh$ = new BehaviorSubject<void>(undefined);
  private zonesRefresh$ = new BehaviorSubject<void>(undefined);
  private reportsRefresh$ = new BehaviorSubject<void>(undefined);
  private auditLogsRefresh$ = new Subject<void>();
  private settingsRefresh$ = new Subject<void>();

  // The users list is heavy: one reload per second at most, whatever the number of events
  public users$: Observable<AdminUser[]> = this.usersRefresh$.pipe(
    auditTime(1000),
    startWith(undefined),
    switchMap(() => this.http.get<AdminUser[]>(`${this.apiUrl}/users`)),
    shareReplay(1)
  );

  public auditLogs$: Observable<AdminLog[]> = this.auditLogsRefresh$.pipe(
    auditTime(1000),
    startWith(undefined),
    switchMap(() => this.http.get<AdminLog[]>(`${this.apiUrl}/logs`)),
    shareReplay(1)
  );

  public settings$: Observable<AdminSetting[]> = this.settingsRefresh$.pipe(
    startWith(undefined),
    switchMap(() => this.http.get<AdminSetting[]>(`${this.apiUrl}/settings`)),
    shareReplay(1)
  );

  /** Mail server, SMS provider and contact settings (SITE right only). */
  public siteConfig$: Observable<SiteConfig> = this.settingsRefresh$.pipe(
    startWith(undefined),
    switchMap(() => this.http.get<SiteConfig>(`${this.apiUrl}/config`)),
    shareReplay({ bufferSize: 1, refCount: true })
  );

  /** Saves a whole group once the server has checked that it works. */
  async saveConfig(group: ConfigGroupName, values: Record<string, string>, password: string): Promise<void> {
    await firstValueFrom(this.http.put(`${this.apiUrl}/config/${group}`, { values, password }));
    this.settingsRefresh$.next();
  }

  /** Back to the server's own configuration. */
  async resetConfig(group: ConfigGroupName, password: string): Promise<void> {
    await firstValueFrom(this.http.post(`${this.apiUrl}/config/${group}/reset`, { values: {}, password }));
    this.settingsRefresh$.next();
  }

  /** Sends an email to the admin's own address with these values, saved or not. */
  async sendTestMail(values: Record<string, string>): Promise<void> {
    await firstValueFrom(this.http.post(`${this.apiUrl}/config/mail-test`, { values }));
  }

  /** Saves the given values (all or nothing on the server) and returns the settings as stored. */
  async updateSettings(values: Record<string, number>): Promise<AdminSetting[]> {
    const saved = await firstValueFrom(this.http.put<AdminSetting[]>(`${this.apiUrl}/settings`, { values }));
    this.settingsRefresh$.next();
    return saved;
  }

  public pendingCertificationRequests$: Observable<CertificationRequest[]> = this.certificationRefresh$.pipe(
    switchMap(() => this.http.get<CertificationRequest[]>(`${this.apiUrl}/certification-requests`)),
    shareReplay(1)
  );

  private ageRefresh$ = new BehaviorSubject<void>(undefined);
  /** Age verifications waiting for an admin, oldest first (Certifications tab, with the photo ones). */
  public pendingAgeVerifications$: Observable<AgeVerificationRequest[]> = this.ageRefresh$.pipe(
    switchMap(() => this.http.get<AgeVerificationRequest[]>(`${this.apiUrl}/age-verifications`)),
    shareReplay(1)
  );

  refreshAgeVerifications() {
    this.ageRefresh$.next();
  }

  lockAgeVerification(id: number): Promise<AgeVerificationRequest> {
    return firstValueFrom(this.http.post<AgeVerificationRequest>(`${this.apiUrl}/age-verifications/${id}/lock`, {}));
  }

  unlockAgeVerification(id: number): Promise<AgeVerificationRequest> {
    return firstValueFrom(this.http.post<AgeVerificationRequest>(`${this.apiUrl}/age-verifications/${id}/unlock`, {}));
  }

  /** approved: the birthdate read on the document (yyyy-MM-dd); refused: the reason shown to the advertiser. */
  async decideAgeVerification(id: number, decision: { approved: boolean; documentBirthdate?: string; comment?: string }) {
    await firstValueFrom(this.http.post(`${this.apiUrl}/age-verifications/${id}/decision`, decision));
    this.refreshAgeVerifications();
    this.refreshPendingCounts();
  }

  async revokeAgeCertification(workerId: string, reason: string) {
    await firstValueFrom(this.http.post(`${this.apiUrl}/age-verifications/revoke`, { workerId, reason }));
  }

  public services$: Observable<Service[]> = this.servicesRefresh$.pipe(
    switchMap(() => this.http.get<Service[]>(`${environment.apiBase}/common/services`)),
    shareReplay(1)
  );

  public zones$: Observable<GeographicZoneWithParent[]> = this.zonesRefresh$.pipe(
    switchMap(() => this.http.get<GeographicZoneWithParent[]>(`${this.apiUrl}/regions-flat`)),
    shareReplay(1)
  );

  private flaggedCommentsRefresh$ = new BehaviorSubject<void>(undefined);

  /** Comments flagged by advertisers, hidden until an admin deletes or restores them (oldest flag first). */
  public flaggedComments$: Observable<FlaggedComment[]> = this.flaggedCommentsRefresh$.pipe(
    switchMap(() => this.http.get<FlaggedComment[]>(`${this.apiUrl}/comments/flagged`)),
    shareReplay(1)
  );

  public reportsSummary$: Observable<AdminWorkerReport[]> = this.reportsRefresh$.pipe(
    switchMap(() => this.http.get<AdminWorkerReport[]>(`${this.apiUrl}/reports-summary`)),
    shareReplay(1)
  );

  constructor(private http: HttpClient, private zone: NgZone, private authService: AuthService) {
    this.pendingCountsBurst$.pipe(auditTime(1000)).subscribe(() => this.refreshPendingCounts());
    // (Re)open the stream on every admin login, close it on logout
    this.authService.isAuthenticated$.subscribe(isAuth => {
      // An admin without a pseudonym reaches only their account: nothing to open yet
      if (isAuth && this.authService.isActiveAdmin) {
        this.initAdminSseListener();
        this.refreshPendingCounts();
      } else if (!isAuth) {
        this.closeAdminStream();
        this.pendingCountsSubject.next(NO_PENDING);
      }
    });
  }

  private initAdminSseListener() {
    if (this.adminEventSource) return;
    const token = localStorage.getItem('auth_token');
    if (!token) return;

    this.adminEventSource = new EventSource(`${this.apiUrl}/stream?token=${token}`);

    // 1. Certification events
    const certificationEvents = [
      'CERTIFICATION_UPDATED',
      'CERTIFICATION_LOCKED',
      'CERTIFICATION_UNLOCKED',
      'CERTIFICATION_PROCESSED'
    ];

    certificationEvents.forEach(eventName => {
      this.adminEventSource?.addEventListener(eventName, () => {
        this.zone.run(() => {
          this.refreshCertifications();
          this.refreshUsers(); // The users table shows the certification status
          this.refreshPendingCounts();
        });
      });
    });

    // Bans, locks, deletions, invitations made by another admin
    // Also sent when an advertiser declares (or corrects) an age under 18: pending counts
    this.adminEventSource.addEventListener('USERS_UPDATED', (event) => {
      this.zone.run(() => {
        this.refreshUsers();
        this.pendingCountsBurst$.next();
      });
      this.emitWorkerChanged(event as MessageEvent);
    });

    // An advertiser changed their own profile (the users table does not need it, an open profile does)
    this.adminEventSource.addEventListener('WORKER_UPDATED', (event) => this.emitWorkerChanged(event as MessageEvent));

    // Any admin action adds a line to the audit log
    this.adminEventSource.addEventListener('AUDIT_LOG_UPDATED', () => {
      this.zone.run(() => this.auditLogsRefresh$.next());
    });

    // Settings changed by another admin
    this.adminEventSource.addEventListener('SETTINGS_UPDATED', () => {
      this.zone.run(() => this.settingsRefresh$.next());
    });

    this.adminEventSource.addEventListener('AGE_CERTIFICATION_UPDATED', () => {
      this.zone.run(() => {
        this.refreshAgeVerifications();
        this.refreshPendingCounts();
      });
    });

    this.adminEventSource.addEventListener('COMMENT_UPDATED', () => {
      this.zone.run(() => {
        this.flaggedCommentsRefresh$.next();
        this.refreshPendingCounts();
      });
    });

    this.adminEventSource.addEventListener('REPORT_UPDATED', () => {
      this.zone.run(() => {
        this.refreshReports();
        this.refreshPendingCounts();
      });
    });

    // Support messages: a user wrote, or an admin replied / closed / reopened
    this.adminEventSource.addEventListener('SUPPORT_UPDATED', (event) => {
      this.zone.run(() => {
        this.refreshPendingCounts();
        this.supportChanged$.next(Number((event as MessageEvent).data));
      });
    });

    // 2. Service management events
    this.adminEventSource.addEventListener('SERVICES_UPDATED', () => {
      this.zone.run(() => this.refreshServices());
    });

    // 3. Region management events
    const regionEvents = ['REGIONS_UPDATED', 'ZONE_CREATED', 'ZONE_MODIFIED'];
    regionEvents.forEach(eventName => {
      this.adminEventSource?.addEventListener(eventName, () => {
        this.zone.run(() => this.refreshZones());
      });
    });


    // The team changed; if it is our own rights, the dashboard follows them at once
    this.adminEventSource.addEventListener('ADMINS_UPDATED', (event) => {
      this.zone.run(() => {
        this.adminsChanged.next();
        const id = String((event as MessageEvent).data ?? '').replace(/"/g, '');
        if (id && id === this.authService.getUser()?.id) this.authService.reloadAccount();
      });
    });

    this.adminEventSource.onerror = (err) => {
      console.warn('Admin SSE stream interrupted', err);
      if (this.adminEventSource?.readyState === EventSource.CLOSED) {
        this.closeAdminStream();
      }
    };
  }

  public refreshCertifications() {
    this.certificationRefresh$.next();
  }

  public refreshServices() {
    this.servicesRefresh$.next();
  }

  public refreshZones() {
    this.zonesRefresh$.next();
  }

  public refreshUsers() {
    this.usersRefresh$.next();
  }

  public refreshReports() {
    this.reportsRefresh$.next();
  }

  public refreshPendingCounts() {
    // Waiting items are moderation work: other admins have no badges
    if (!this.authService.hasRight(AdminRight.MODERATION)) {
      this.pendingCountsSubject.next(NO_PENDING);
      return;
    }
    this.http.get<PendingCounts>(`${this.apiUrl}/pending-counts`).subscribe({
      next: counts => this.pendingCountsSubject.next(counts),
      error: err => console.warn('Could not load the pending counts', err),
    });
  }

  // ── Support messages ──────────────────────────────────────────────────────

  /** Inbox, oldest conversation first. {@code q}: user name, email or id, ticket number (#12), subject. */
  /** admin: only the conversations where this admin wrote ('' = all). */
  getSupportTickets(status: TicketFilter, q: string, admin = ''): Observable<AdminSupportTicket[]> {
    let params = new HttpParams().set('status', status);
    if (q.trim()) params = params.set('q', q.trim());
    if (admin) params = params.set('admin', admin);
    return this.http.get<AdminSupportTicket[]>(`${this.apiUrl}/support/tickets`, {params});
  }

  getSupportTicket(id: number): Observable<AdminSupportTicketDetail> {
    return this.http.get<AdminSupportTicketDetail>(`${this.apiUrl}/support/tickets/${id}`);
  }

  replyToSupportTicket(id: number, content: string): Observable<AdminSupportTicketDetail> {
    return this.http.post<AdminSupportTicketDetail>(`${this.apiUrl}/support/tickets/${id}/messages`, {content});
  }

  /** A conversation the admin starts with a visitor or an advertiser (it appears in their messages). */
  startSupportTicket(userId: string, subject: string, message: string): Observable<AdminSupportTicketDetail> {
    return this.http.post<AdminSupportTicketDetail>(`${this.apiUrl}/support/tickets`, {userId, subject, message});
  }

  /** Handled without a reply: leaves the "to handle" list. */
  closeSupportTicket(id: number): Observable<AdminSupportTicketDetail> {
    return this.http.post<AdminSupportTicketDetail>(`${this.apiUrl}/support/tickets/${id}/close`, {});
  }

  reopenSupportTicket(id: number): Observable<AdminSupportTicketDetail> {
    return this.http.post<AdminSupportTicketDetail>(`${this.apiUrl}/support/tickets/${id}/reopen`, {});
  }

  public closeAdminStream() {
    if (this.adminEventSource) {
      this.adminEventSource.close();
      this.adminEventSource = null;
    }
  }

  getUsers(): Observable<AdminUser[]> {
    return this.http.get<AdminUser[]>(`${this.apiUrl}/users`);
  }

  getCertificationRequests(): Observable<CertificationRequest[]> {
    return this.http.get<CertificationRequest[]>(`${this.apiUrl}/certification-requests`);
  }

  getGeographicZones(): Observable<GeographicZoneWithParent[]> {
    return this.http.get<GeographicZoneWithParent[]>(`${this.apiUrl}/regions-flat`);
  }

  getWorkerPrivateProfile(workerId: string): Observable<WorkerPrivateProfile> {
    return this.http.get<WorkerPrivateProfile>(`${this.apiUrl}/workers/${workerId}`);
  }

  updateWorkerStatus(workerId: string, statusPayload: { locked?: boolean; banned?: boolean; }): Observable<any> {
    return this.http.post<any>(`${this.apiUrl}/profiles/${workerId}/status`, statusPayload).pipe(
      tap(() => this.refreshUsers())
    );
  }

  /** Deletes any comment (moderation), whoever wrote it. */
  deleteComment(commentId: number): Promise<unknown> {
    return firstValueFrom(this.http.delete(`${this.apiUrl}/comments/${commentId}`))
      .finally(() => this.flaggedCommentsRefresh$.next());
  }

  /** The flag was not justified: the comment is public again (and cannot be flagged again until edited). */
  restoreComment(commentId: number): Promise<unknown> {
    return firstValueFrom(this.http.post(`${this.apiUrl}/comments/${commentId}/restore`, {}))
      .finally(() => this.flaggedCommentsRefresh$.next());
  }

  /** The flag was justified: hidden for good, and its author cannot write another comment on this profile. */
  rejectComment(commentId: number): Promise<unknown> {
    return firstValueFrom(this.http.post(`${this.apiUrl}/comments/${commentId}/reject`, {}))
      .finally(() => this.flaggedCommentsRefresh$.next());
  }

  /** Every sending of an advertiser's identity documents, most recent first (closed accounts included). */
  identityDocuments(workerId: string): Observable<IdentityDocumentSet[]> {
    return this.http.get<IdentityDocumentSet[]>(`${this.apiUrl}/workers/${workerId}/identity-documents`);
  }

  /** Deletes an account; an advertiser's is closed instead (identity documents kept, see the backend). */
  deleteUser(userId:string):Observable<any>{
    return this.http.delete(`${this.apiUrl}/users/${userId}`).pipe(
      tap(() => this.refreshUsers())
    );
  }

  updateDaysCredit(workerId: string, newDaysValue: number, reason: string): Observable<any> {
    const payload = { workerId, newDaysValue, reason };
    return this.http.post(`${this.apiUrl}/profiles/update-days`, payload).pipe(
      tap(() => this.refreshUsers())
    );
  }

  verifyCertification(requestId: number, approved: boolean, comment: string): Observable<any> {
    const payload = { requestId, approved, comment };
    return this.http.post(`${this.apiUrl}/profiles/verify-certification`, payload).pipe(
      tap(() => {
        this.refreshCertifications();
        this.refreshUsers();
      })
    );
  }

  revokeCertification(workerId: string, reason: string): Observable<any> {
    const payload = { workerId, reason };
    return this.http.post(`${this.apiUrl}/profiles/revoke-certification`, payload).pipe(
      tap(() => {
        this.refreshCertifications();
      })
    )
  }

  unlockCertificationReview(certificationId: number): Observable<boolean> {
    return this.http.post<boolean>(`${this.apiUrl}/certification-request/${certificationId}/unlock`, {});
  }

  lockCertificationReview(certificationId: number, lock: boolean): Observable<{ success: boolean }> {
    const params = new HttpParams().set('lock', lock.toString());
    return this.http.post<{ success: boolean }>(`${this.apiUrl}/certification-request/${certificationId}/lock`, {}, { params });
  }

  getAuditLogs(): Observable<AdminLog[]> {
    return this.auditLogs$;
  }

  // ── SERVICES ──────────────────────────────────────────

  updateService(servicePayload: { id?: number; name: string; description?: string }): Observable<any> {
    return this.http.post(`${this.apiUrl}/service`, servicePayload).pipe(
      tap(() => this.refreshServices())
    );
  }

  deleteService(serviceId: number): Observable<any> {
    return this.http.delete(`${this.apiUrl}/services/${serviceId}`).pipe(
      tap(() => this.refreshServices())
    );
  }

  // ── ZONES / REGIONS ───────────────────────────────────

  updateRegion(regionPayload: { id?: number; name: string; parentId?: number | null }): Observable<any> {
    return this.http.post(`${this.apiUrl}/region`, regionPayload).pipe(
      tap(() => this.refreshZones())
    );
  }

  deleteRegion(regionId: number): Observable<any> {
    return this.http.delete(`${this.apiUrl}/regions/${regionId}`).pipe(
      tap(() => this.refreshZones())
    );
  }

  // ── REPORTS ───────────────────────────────────

  dismissReport(reportId: number): Observable<any> {
    return this.http.post(`${this.apiUrl}/reports/${reportId}/dismiss`, {}).pipe(
      tap(() => this.refreshReports())
    );
  }

  // ── ADMINS ───────────────────────────────────

  /** Fires when an admin's rights or account changed (team table). */
  private adminsChanged = new Subject<void>();
  readonly adminsChanged$ = this.adminsChanged.asObservable();

  /** Number of admins in the team table (tab counter), updated by every getAdmins. */
  private teamSize = new BehaviorSubject<number | null>(null);
  readonly teamSize$ = this.teamSize.asObservable();

  /** Every admin, super admins first, with their rights. */
  getAdmins(): Observable<TeamAdmin[]> {
    return this.http.get<TeamAdmin[]>(`${this.apiUrl}/admins`).pipe(
      tap(admins => this.teamSize.next(admins.length))
    );
  }

  updateAdminRights(id: string, rights: AdminRight[]): Observable<TeamAdmin> {
    return this.http.put<TeamAdmin>(`${this.apiUrl}/admins/${id}/rights`, { rights }).pipe(
      tap(() => this.adminsChanged.next())
    );
  }

  /** superAdmin: the new account gets every right (only a super admin may ask it, checked by the server). */
  inviteAdmin(email: string, rights: AdminRight[], superAdmin = false): Observable<TeamAdmin> {
    return this.http.post<TeamAdmin>(`${this.apiUrl}/invite`, { email, rights, superAdmin }).pipe(
      tap(() => { this.refreshUsers(); this.adminsChanged.next(); })
    );
  }
}
