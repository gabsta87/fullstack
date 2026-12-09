import {Injectable} from '@angular/core';
import {ActivatedRoute, Router} from '@angular/router';
import {ModalController} from '@ionic/angular';
import {BehaviorSubject, combineLatest, firstValueFrom, map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminRight, UserRole} from '../../models/roles';
import {AdminUser} from '../../models/user.model';
import {AdminLog, CertificationRequest} from '../../models/common.model';
import {EMPTY_USER_DATE_FILTER, UserDateFilter, UserStatusFilter} from '../../utils/admin-users';
import {EMPTY_REPORT_FILTER, ReportFilter} from '../../utils/reports';
import {AuditLogFilter, EMPTY_AUDIT_LOG_FILTER, filterAuditLogs} from '../../utils/audit-log-filter';
import {CertificationFilter} from '../../utils/certification-rows';
import {InputLimits} from '../../utils/input-limits';
import {PhotoReviewModalComponent} from '../photo-review-modal/photo-review-modal.component';

export type AdminTab = 'users' | 'certifications' | 'reports' | 'messages' | 'directory' | 'services' | 'zones' | 'legal' | 'logs' | 'team' | 'settings';
const MODERATION_TABS: AdminTab[] = ['users', 'certifications', 'reports', 'messages', 'directory'];
const SITE_TABS: AdminTab[] = ['services', 'zones'];
/** Every admin reads them; changes need a right (legal texts: LEGAL), checked by the backend. */
const OPEN_TABS: AdminTab[] = ['legal', 'logs', 'team', 'settings'];

/**
 * State of the admin dashboard shared by its tabs, provided by AdminDashboardComponent (one per dashboard).
 *
 * Each tab is its own component, created when the tab opens: the filters an admin set are kept here, so that they
 * are still there when the admin comes back to the tab. The links from one tab to another (an account of the log
 * shown in the users table, a report of the log in the reports tab...) and the account actions used by several
 * tabs (ban, lock, message, profile, certification review) live here too.
 */
@Injectable()
export class AdminDashboardContext {
  private tab: AdminTab = 'users';

  constructor(private adminService: AdminService, private authService: AuthService, private router: Router,
              private route: ActivatedRoute, private modalController: ModalController,
              private languageService: LanguageManagerService) {
    this.certificationKindCounts$ = combineLatest([adminService.pendingCertificationRequests$, adminService.pendingAgeVerifications$]).pipe(
      map(([photo, age]) => ({ photo: (photo || []).length, age: (age || []).length })));
    this.displayedAuditLogs$ = combineLatest([adminService.getAuditLogs(), this.auditLogFilter$]).pipe(
      map(([logs, filter]) => filterAuditLogs(logs, filter)));
  }

  // ── Tabs ──

  /**
   * The open tab, kept in the address (?tab=reports): back from a profile (button or browser back) reopens it.
   * The address is replaced, not pushed: switching tabs adds no history entry.
   */
  get currentTab(): AdminTab {
    return this.tab;
  }

  set currentTab(tab: AdminTab) {
    if (tab === this.tab) return;
    this.tab = tab;
    this.router.navigate([], { relativeTo: this.route, queryParams: { tab }, queryParamsHandling: 'merge', replaceUrl: true });
  }

  /** The tab of the address if this admin may open it, otherwise the first one they may see. */
  openFirstTab(): void {
    const wanted = this.route.snapshot.queryParamMap.get('tab');
    if (this.mayOpen(wanted)) this.tab = wanted;
    else if (!this.canModerate) this.currentTab = this.canEditSite ? 'services' : 'team';
  }

  /** A tab this admin may open (the backend checks the rights anyway). */
  private mayOpen(tab: string | null): tab is AdminTab {
    if (!tab) return false;
    if (OPEN_TABS.includes(tab as AdminTab)) return true;
    if (MODERATION_TABS.includes(tab as AdminTab)) return this.canModerate;
    if (SITE_TABS.includes(tab as AdminTab)) return this.canEditSite;
    return false;
  }

  /** Daily moderation tabs (users, certifications, reports, messages, directory): the MODERATION right. */
  get canModerate(): boolean {
    return this.authService.hasRight(AdminRight.MODERATION);
  }

  /** Site settings, zones and services: the SITE right. */
  get canEditSite(): boolean {
    return this.authService.hasRight(AdminRight.SITE);
  }

  // ── Users tab ──

  usersSearch = '';
  selectedRole: string | null = null;
  readonly userStatusFilter$ = new BehaviorSubject<UserStatusFilter | null>(null);
  readonly userDateFilter$ = new BehaviorSubject<UserDateFilter>({ ...EMPTY_USER_DATE_FILTER });

  get userStatusFilter(): UserStatusFilter | null { return this.userStatusFilter$.value; }
  get userDateFilter(): UserDateFilter { return this.userDateFilter$.value; }

  setUserStatusFilter(filter: UserStatusFilter | null): void {
    this.userStatusFilter$.next(filter);
  }

  setUserDateFilter(change: Partial<UserDateFilter>): void {
    this.userDateFilter$.next({ ...this.userDateFilter$.value, ...change });
  }

  /** The users table, searched on this account (email, or name). */
  showUserInTable(query: string): void {
    this.usersSearch = query;
    this.selectedRole = null;
    this.setUserStatusFilter(null);
    this.currentTab = 'users';
  }

  /** The red minors badge of the users tab: the tab, filtered on minors. */
  showMinors(): void {
    this.setUserStatusFilter('MINOR');
    this.currentTab = 'users';
  }

  // ── Other tabs ──

  readonly certificationFilter$ = new BehaviorSubject<CertificationFilter>('all');
  /** Pending requests of each kind: the certifications tab and its filter buttons. */
  readonly certificationKindCounts$: Observable<{ photo: number; age: number }>;

  reportsView: 'profiles' | 'all' | 'comments' = 'profiles';
  reportFilter: ReportFilter = { ...EMPTY_REPORT_FILTER };
  /** Reported advertisers whose reports are unfolded (reports tab, by profile). */
  readonly expandedReports = new Set<string>();

  /** From the audit log: the reports tab, all reports, on this one. */
  showReport(reportId: number): void {
    this.reportsView = 'all';
    this.reportFilter = { ...EMPTY_REPORT_FILTER, reportId };
    this.currentTab = 'reports';
  }

  readonly serviceSearch$ = new BehaviorSubject<string>('');
  readonly zoneSearch$ = new BehaviorSubject<string>('');
  /** Parent zones shown with their children (collapsed by default: real lists get long). */
  readonly expandedZones$ = new BehaviorSubject<Set<number>>(new Set());
  readonly auditLogFilter$ = new BehaviorSubject<AuditLogFilter>(EMPTY_AUDIT_LOG_FILTER);
  /** The audit log (newest first, sorted by the server) filtered by admin, action and target: the logs tab and its count. */
  readonly displayedAuditLogs$: Observable<AdminLog[]>;

  // ── Account actions shared by several tabs ──

  viewProfile(user: { id: string; role?: string }): void {
    if (user.role === UserRole.WORKER) {
      this.router.navigate(['/profile'], { queryParams: { id: user.id }, state: { from: this.router.url } });
    } else {
      alert(this.languageService.msg('admin_not_worker', { role: user.role ?? '' }));
    }
  }

  async banUser(userId: string, currentlyBanned: boolean): Promise<void> {
    try {
      await firstValueFrom(this.adminService.updateWorkerStatus(userId, { banned: !currentlyBanned }));
      this.adminService.refreshReports();
      this.adminService.refreshUsers();
    } catch (err) {
      console.error('Ban change failed', err);
    }
  }

  async setLocked(userId: string, locked: boolean): Promise<void> {
    try {
      await firstValueFrom(this.adminService.updateWorkerStatus(userId, { locked }));
    } catch (err) {
      console.error('Lock change failed', err);
    }
  }

  /** A message to an account (a conversation in its messages, started by the admin). */
  async writeTo(userId: string, subjectKey: string): Promise<void> {
    const message = prompt(this.languageService.msg('admin_message_prompt'));
    if (message === null || !message.trim()) return;
    try {
      await firstValueFrom(this.adminService.startSupportTicket(userId, this.languageService.msg(subjectKey),
        message.trim().slice(0, InputLimits.SUPPORT_MESSAGE_MAX)));
      alert(this.languageService.msg('admin_message_sent'));
    } catch (err) {
      console.error('Could not send the message', err);
      alert(this.languageService.msg('admin_request_error'));
    }
  }

  // ── Photo certification review (certifications tab, and the users table) ──

  /** A request waiting for an admin: locked for this admin while the review is open (refused if another admin has it). */
  async reviewPhotoCertification(request: CertificationRequest): Promise<void> {
    const tokenData = this.authService.getDecodedToken();
    const currentAdminId = tokenData?.id || tokenData?.userId;
    if (request.underReview && request.lockedByAdminId && request.lockedByAdminId !== currentAdminId) {
      alert(this.languageService.msg('admin_request_locked'));
      return;
    }
    try {
      await firstValueFrom(this.adminService.lockCertificationReview(request.id, true));
    } catch (err) {
      console.error('Could not lock the request', err);
      alert(this.languageService.msg('admin_request_open_error'));
      return;
    }
    try {
      const details = await firstValueFrom(this.adminService.getWorkerPrivateProfile(request.workerId));
      await this.openPhotoReview(request, details, false);
    } catch (err) {
      console.error('Could not load the request', err);
      alert(this.languageService.msg('admin_request_open_error'));
      this.adminService.unlockCertificationReview(request.id).subscribe();
    }
  }

  /**
   * From the users table: a request waiting for an admin opens for review (locked, like in the certifications tab);
   * an approved or refused one opens read-only, with the refusal reason.
   */
  async openUserCertification(user: AdminUser): Promise<void> {
    try {
      const details = await firstValueFrom(this.adminService.getWorkerPrivateProfile(user.id));
      const request = details.certificationRequest;
      if (!request) {
        alert(this.languageService.msg('admin_request_open_error'));
        return;
      }
      if (request.status === 'PENDING_APPROVAL') {
        await this.reviewPhotoCertification(request);
      } else {
        await this.openPhotoReview(request, details, true);
      }
    } catch (err) {
      console.error('Could not load the certification', err);
      alert(this.languageService.msg('admin_request_open_error'));
    }
  }

  private async openPhotoReview(request: CertificationRequest, details: PhotoReviewModalComponent['details'],
                                readOnly: boolean): Promise<void> {
    const modal = await this.modalController.create({
      component: PhotoReviewModalComponent,
      componentProps: { request, details, readOnly },
    });
    await modal.present();
    // The advertiser's profile, asked from the modal: opened once the review is released
    const { role } = await modal.onWillDismiss();
    if (role === 'profile') this.viewProfile({ id: details.id, role: UserRole.WORKER });
  }
}
