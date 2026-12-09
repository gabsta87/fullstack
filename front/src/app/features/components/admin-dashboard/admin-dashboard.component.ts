import { Component, OnInit, OnDestroy, HostListener, ChangeDetectionStrategy, ViewChild } from '@angular/core';
import { Table } from 'primeng/table';
import { CommonModule, Location } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  IonBadge,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonLabel,
  IonModal,
  IonSegment,
  IonSegmentButton,
  IonTitle,
  IonToolbar,
} from '@ionic/angular';
import { TableModule } from 'primeng/table';
import { InputTextModule } from 'primeng/inputtext';
import { TagModule } from 'primeng/tag';
import { AdminService } from '../../services/admin-service';
import { addIcons } from "ionicons";
import {
  addOutline, chevronBackOutline, chevronForwardOutline, closeOutline, trashOutline, personAddOutline,
  shieldCheckmarkOutline, lockClosedOutline, lockOpenOutline, closeCircleOutline, alertCircleOutline, searchOutline,
      chevronDownOutline, personCircleOutline, mailOutline, banOutline, checkmarkDoneOutline, optionsOutline, flag, eyeOutline,
      idCardOutline, cameraOutline, checkmarkOutline
} from "ionicons/icons";
import {BehaviorSubject, combineLatest, firstValueFrom, map, Observable, Subject} from "rxjs";
import { startWith, switchMap, tap } from "rxjs/operators";
import {
  certificationNeedsAction, EMPTY_USER_DATE_FILTER, filterUsersByDate, filterUsersByStatus, hasCertificationToOpen,
  isMinorUser, USER_DATE_FIELDS, USER_STATUS_FILTERS, UserDateFilter, UserStatusFilter
} from "../../utils/admin-users";
import {searchServices, searchZones} from "../../utils/admin-lists";
import {ADMIN_DATE, ADMIN_DATE_TIME} from "../../utils/admin-dates";
import {InputLimits} from "../../utils/input-limits";
import { AdminLog, AdminSetting, AgeVerificationRequest, CertificationRequest, Service } from "../../models/common.model";
import { changedSettings, settingsError } from "../../utils/settings-form";
import { GeographicZoneWithParent } from "../../models/filter.model";
import { WorkerPrivateProfile, AdminUser } from "../../models/user.model";
import { AuthService } from "../../services/auth.service";
import { AdminRight, UserRole } from "../../models/roles";
import { canManageAccount } from "../../utils/admin-rights";
import { AdminTeamComponent } from "../admin-team/admin-team.component";
import { AdminLegalComponent } from "../admin-legal/admin-legal.component";
import { auditLogChoices, AuditLogFilter, EMPTY_AUDIT_LOG_FILTER, filterAuditLogs } from "../../utils/audit-log-filter";
import {Select} from "primeng/select";
import {loadUserColumns, saveUserColumns, USER_COLUMNS, UserColumn} from "../../utils/user-columns";
import {AdminWorkerReport, FlaggedComment, ReportRow} from "../../models/items.model";
import {EMPTY_REPORT_FILTER, filterReports, flattenReports, ReportFilter, reportIdOfLog} from "../../utils/reports";
import {ActivatedRoute, Router} from "@angular/router";
import {LanguageManagerService} from "../../services/language-manager.service";
import {profileIssueKeys} from "../../utils/error-messages";
import {HeaderComponent} from "../header/header.component";
import {AdminSupportComponent} from "../admin-support/admin-support.component";
import {AdminDirectoryComponent} from "../admin-directory/admin-directory.component";
import {AdminDirectoryConfigComponent} from "../admin-directory-config/admin-directory-config.component";
import {PendingCounts} from "../../models/support.model";
import {CertificationFilter, CertificationRow, certificationRows, profileImages, referenceImages, rowImages} from "../../utils/certification-rows";
import {ImageViewerComponent} from "../image-viewer/image-viewer.component";
import {PrivateThumbComponent} from "../private-thumb/private-thumb.component";
import {birthdateCheck} from "../../utils/age-review";
import {AgeReviewModalComponent} from "../age-review-modal/age-review-modal.component";
import {ModalController} from "@ionic/angular";
import {RefusalModalComponent} from "../refusal-modal/refusal-modal.component";
import {RefusalReasonsComponent} from "../refusal-reasons/refusal-reasons.component";
import {AGE_REFUSAL_REASONS, PHOTO_REFUSAL_REASONS} from "../../utils/refusal-reasons";

type AdminTab = 'users' | 'certifications' | 'reports' | 'messages' | 'directory' | 'services' | 'zones' | 'legal' | 'logs' | 'team' | 'settings';
const MODERATION_TABS: AdminTab[] = ['users', 'certifications', 'reports', 'messages', 'directory'];
const SITE_TABS: AdminTab[] = ['services', 'zones'];
/** Every admin reads them; changes need a right (legal texts: LEGAL), checked by the backend. */
const OPEN_TABS: AdminTab[] = ['legal', 'logs', 'team', 'settings'];

@Component({
    selector: 'app-admin-dashboard',
    imports: [RefusalReasonsComponent, ImageViewerComponent, PrivateThumbComponent, CommonModule, FormsModule, IonBadge, IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonLabel, IonModal, IonSegment, IonSegmentButton, IonTitle, IonToolbar, TableModule, InputTextModule, TagModule, Select,
        HeaderComponent, AdminSupportComponent, AdminDirectoryComponent, AdminDirectoryConfigComponent, AdminTeamComponent, AdminLegalComponent],
    templateUrl: './admin-dashboard.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./admin-dashboard.component.scss']
})
export class AdminDashboardComponent implements OnInit, OnDestroy {
  /** Object URL of the private certification photo currently displayed (released on close). */
  private certificationObjectUrl: string | null = null;

  private tab: AdminTab = 'users';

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

  /** Messages, certifications and reports waiting for an admin: red badges on their tabs. */
  get pendingCounts$(): Observable<PendingCounts> {
    return this.adminService.pendingCounts$;
  }

  users$!: Observable<AdminUser[]>;
  /** The users table: users$ narrowed by the status filter (the role and search filters are the table's own). */
  displayedUsers$!: Observable<AdminUser[]>;
  userStatusFilter: UserStatusFilter | null = null;
  private userStatusFilter$ = new BehaviorSubject<UserStatusFilter | null>(null);
  readonly isMinorUser = isMinorUser;
  readonly certificationNeedsAction = certificationNeedsAction;
  readonly hasCertificationToOpen = hasCertificationToOpen;

  setUserStatusFilter(filter: UserStatusFilter | null): void {
    this.userStatusFilter = filter;
    this.userStatusFilter$.next(filter);
  }

  /** Range of days on one date of the users (registration by default). */
  readonly userDateFields = USER_DATE_FIELDS;
  userDateFilter: UserDateFilter = { ...EMPTY_USER_DATE_FILTER };
  private userDateFilter$ = new BehaviorSubject<UserDateFilter>(this.userDateFilter);

  setUserDateFilter(change: Partial<UserDateFilter>): void {
    this.userDateFilter = { ...this.userDateFilter, ...change };
    this.userDateFilter$.next(this.userDateFilter);
  }

  /** Dates of the dashboard: 31.12.2026 (and 31.12.2026 14:05). */
  readonly adminDate = ADMIN_DATE;
  readonly adminDateTime = ADMIN_DATE_TIME;

  /** The red minors badge of the users tab: the tab, filtered on minors. */
  showMinors(event: Event): void {
    event.stopPropagation();
    this.setUserStatusFilter('MINOR');
    this.currentTab = 'users';
  }

  /** Columns shown in the users table (the admin's choice, kept in this browser). */
  userColumns: UserColumn[] = loadUserColumns();

  get userColumnOptions() {
    const labels = this.languageService.currentLanguage$.value;
    const name: Record<UserColumn, string | undefined> = {
      email: labels?.common?.email, role: labels?.common?.role, createdAt: labels?.admin?.users_tab?.col_registered,
      birthdate: labels?.common?.birthdate, banned: labels?.common?.banned, locked: labels?.common?.locked,
      status: labels?.common?.status, certification: labels?.admin?.users_tab?.col_certification,
      certifiedAt: labels?.admin?.users_tab?.col_certif_date, actions: labels?.common?.actions,
    };
    return USER_COLUMNS.map(value => ({ label: name[value] ?? value, value }));
  }

  toggleUserColumn(column: UserColumn): void {
    this.userColumns = saveUserColumns(this.col(column)
      ? this.userColumns.filter(c => c !== column) : [...this.userColumns, column]);
  }

  col(column: UserColumn): boolean {
    return this.userColumns.includes(column);
  }

  get userStatusOptions() {
    const labels = this.languageService.currentLanguage$.value?.admin?.users_tab?.status_filter;
    return USER_STATUS_FILTERS.map(value => ({ label: labels?.[value] ?? value, value }));
  }
  pendingCertificationRequests$!: Observable<CertificationRequest[]>;
  /** Photo and age requests together (Certifications tab), filtered by kind. */
  certificationRows$!: Observable<CertificationRow[]>;
  /** Pending count of each kind, for the filter buttons and the tab. */
  certificationKindCounts$!: Observable<{ photo: number; age: number }>;
  private certificationFilter$ = new BehaviorSubject<CertificationFilter>('all');
  get certificationFilter(): CertificationFilter { return this.certificationFilter$.value; }
  set certificationFilter(value: CertificationFilter) { this.certificationFilter$.next(value || 'all'); }
  reportsSummary$!: Observable<AdminWorkerReport[]>;
  services$!: Observable<Service[]>;
  zones$!: Observable<GeographicZoneWithParent[]>;
  auditLogs$!: Observable<AdminLog[]>;
  teamSize$!: Observable<number | null>;
  displayedAuditLogs$!: Observable<AdminLog[]>;
  auditLogChoices$!: Observable<ReturnType<typeof auditLogChoices>>;
  auditLogFilter$ = new BehaviorSubject<AuditLogFilter>(EMPTY_AUDIT_LOG_FILTER);

  setAuditLogFilter(change: Partial<AuditLogFilter>): void {
    this.auditLogFilter$.next({ ...this.auditLogFilter$.value, ...change });
  }
  flatZones$!: Observable<{ id: number; name: string; level: number; parentId: number | null; childCount: number }[]>;
  /** Parent zones shown with their children (collapsed by default: real lists get long). */
  expandedZones = new Set<number>();
  private expandedZones$ = new BehaviorSubject<Set<number>>(this.expandedZones);
  /** Searches of the Services and Zones tabs. */
  serviceSearch = '';
  zoneSearch = '';
  private serviceSearch$ = new BehaviorSubject<string>('');
  private zoneSearch$ = new BehaviorSubject<string>('');
  displayedServices$!: Observable<Service[]>;

  setServiceSearch(text: string): void {
    this.serviceSearch = text;
    this.serviceSearch$.next(text);
  }

  setZoneSearch(text: string): void {
    this.zoneSearch = text;
    this.zoneSearch$.next(text);
  }

  visibleZones$!: Observable<{ id: number; name: string; level: number; parentId: number | null; childCount: number }[]>;

  toggleZone(id: number) {
    if (this.expandedZones.has(id)) this.expandedZones.delete(id); else this.expandedZones.add(id);
    this.expandedZones$.next(this.expandedZones);
  }


  // ── Reports: per profile (pending ones) or every report (dismissed included) ──
  reportsView: 'profiles' | 'all' | 'comments' = 'profiles';
  /** Comments flagged by the advertisers, waiting for an admin. */
  get flaggedComments$(): Observable<FlaggedComment[]> {
    return this.adminService.flaggedComments$;
  }
  /** State buttons of the reports list (null: all), same look as the Messages tab. */
  readonly reportStatuses: ReportFilter['status'][] = ['PENDING', 'DISMISSED', null];
  reportedProfiles$!: Observable<AdminWorkerReport[]>;
  allReports$!: Observable<ReportRow[]>;
  reportFilter: ReportFilter = { ...EMPTY_REPORT_FILTER };
  readonly reportIdOfLog = reportIdOfLog;

  filteredReports(rows: ReportRow[] | null): ReportRow[] {
    return filterReports(rows ?? [], this.reportFilter);
  }

  /** From the audit log: the reports tab, all reports, on this one. */
  showReport(reportId: number) {
    this.reportsView = 'all';
    this.reportFilter = { ...EMPTY_REPORT_FILTER, reportId };
    this.currentTab = 'reports';
  }

  // ── Audit log targets ──
  private pendingUserSearch: string | null = null;

  /** The users table appears after a tab change: the search asked from the log is applied then. */
  @ViewChild('dt') set usersTable(table: Table | undefined) {
    if (!table || this.pendingUserSearch === null) return;
    const query = this.pendingUserSearch;
    this.pendingUserSearch = null;
    setTimeout(() => table.filterGlobal(query, 'contains'));
  }

  /** An advertiser opens their profile (moderation is there); any other account is found in the users table. */
  openLogTarget(log: AdminLog) {
    if (!log.targetId) return;
    if (log.targetType === UserRole.WORKER) {
      this.viewProfile({ id: log.targetId, role: UserRole.WORKER });
    } else {
      this.showUserInTable(log.targetEmail || log.targetLabel || '');
    }
  }

  /** The users table, searched on this account (email, or name). */
  showUserInTable(query: string) {
    this.usersSearch = query;
    this.selectedRole = null;
    this.setUserStatusFilter(null);
    this.pendingUserSearch = query;
    this.currentTab = 'users';
  }

  isAccountTarget(log: AdminLog): boolean {
    return !!log.targetId && ['WORKER', 'CLIENT', 'ADMIN', 'SUPER_ADMIN'].includes(log.targetType ?? '');
  }
  totalReportsCount$!: Observable<number>;

  selectedWorkerDetails: WorkerPrivateProfile | null = null;
  isCertifModalOpen: boolean = false;
  currentCertifRequestId: number | null = null;
  /** The modal shows an already reviewed request: no approve / reject. */
  certifReadOnly = false;
  adminComment: string = '';

  private submitCertification$ = new Subject<{ requestId: number; approved: boolean; comment: string }>();

  selectedRole: string | null = null;
  usersSearch = '';
  readonly emptyAuditLogFilter = EMPTY_AUDIT_LOG_FILTER;

  /** Clears the search and the role filter of the users table. */
  clearUserFilters(table: { filterGlobal(value: string, mode: string): void; filter(value: unknown, field: string, mode: string): void }): void {
    this.usersSearch = '';
    this.selectedRole = null;
    this.setUserStatusFilter(null);
    this.setUserDateFilter({ ...EMPTY_USER_DATE_FILTER });
    table.filterGlobal('', 'contains');
    table.filter(null, 'role', 'equals');
  }

  readonly photoRefusalReasons = PHOTO_REFUSAL_REASONS;

  activePreviewUrl: string | null = null;
  previewImagesList: string[] = [];
  previewIndex: number = 0;
  certificationPreviewList: string[] = [];

  // ── Settings (Administration tab) ──
  settings$!: Observable<AdminSetting[]>;
  /** Values being edited; reset whenever the stored settings change (here or by another admin). */
  settingsDraft: Record<string, number | null> = {};
  settingsSaving = false;
  settingsMessage: { ok: boolean; text: string } | null = null;

  settingsError(settings: AdminSetting[]): string | null {
    return settingsError(settings, this.settingsDraft);
  }

  hasSettingsChanges(settings: AdminSetting[]): boolean {
    return Object.keys(changedSettings(settings, this.settingsDraft)).length > 0;
  }

  settingUnit(key: string, t: any): string {
    if (key === 'STORAGE_LIMIT_MB') return t.admin?.settings?.unit_mb;
    if (key.includes('_DAYS')) return t.admin?.settings?.unit_days;
    if (key.includes('_MINUTES')) return t.admin?.settings?.unit_minutes;
    return t.admin?.settings?.unit_months;
  }

  async saveSettings(settings: AdminSetting[]) {
    if (this.settingsError(settings) || this.settingsSaving) return;
    const values = changedSettings(settings, this.settingsDraft);
    if (Object.keys(values).length === 0) return;
    this.settingsSaving = true;
    this.settingsMessage = null;
    try {
      await this.adminService.updateSettings(values);
      this.settingsMessage = { ok: true, text: this.languageService.msg('admin_settings_saved') };
    } catch (err) {
      console.error('Could not save the settings', err);
      this.settingsMessage = { ok: false, text: this.languageService.msg('admin_settings_error') };
    } finally {
      this.settingsSaving = false;
    }
  }

  constructor(
    private adminService: AdminService,
    private location: Location,
    private authService: AuthService,
    private router : Router,
    private route: ActivatedRoute,
    private modalController: ModalController,
    protected languageService : LanguageManagerService
  ) {
    addIcons({ addOutline, trashOutline, chevronBackOutline, chevronForwardOutline, closeOutline,
      personAddOutline, shieldCheckmarkOutline, lockClosedOutline, lockOpenOutline, closeCircleOutline, alertCircleOutline, searchOutline,
      chevronDownOutline, personCircleOutline, mailOutline, banOutline, checkmarkDoneOutline, optionsOutline, flag, eyeOutline,
      idCardOutline, cameraOutline, checkmarkOutline
    });
  }

  /** Ban, lock and delete are only offered on accounts the current admin may act on (see canManageAccount). */
  canManage(user: AdminUser): boolean {
    return canManageAccount(this.authService.getUser(), user);
  }

  @HostListener('window:beforeunload')
  unloadHandler() {
    if (this.currentCertifRequestId) {
      this.adminService.unlockCertificationReview(this.currentCertifRequestId).subscribe();
    }
  }

  get roleOptions() {
    const currentLang = this.languageService.currentLanguage$.value?.admin?.roles;
    return [
      { label: currentLang?.all, value: null },
      { label: currentLang?.admin, value: UserRole.ADMIN },
      { label: currentLang?.client, value: UserRole.CLIENT },
      { label: currentLang?.worker, value: UserRole.WORKER }
    ];
  }

  ngOnInit() {
    // Without moderation, the dashboard opens on what this admin may see
    // The tab of the address first (back from a profile); otherwise the first one this admin may see
    const wanted = this.route.snapshot.queryParamMap.get('tab');
    if (this.mayOpen(wanted)) this.tab = wanted;
    else if (!this.canModerate) this.currentTab = this.canEditSite ? 'services' : 'team';
    // Users come from the service's reactive stream
    this.users$ = this.adminService.users$;
    const reportedIds$ = this.adminService.reportsSummary$.pipe(
      map(list => new Set((list || []).filter(w => w.reportCount > 0).map(w => w.workerId))),
      startWith(new Set<string>())
    );
    this.displayedUsers$ = combineLatest([this.users$, reportedIds$, this.userStatusFilter$, this.userDateFilter$]).pipe(
      map(([users, reportedIds, filter, dates]) => filterUsersByDate(filterUsersByStatus(users || [], filter, reportedIds), dates))
    );

    // Team tab counter: loaded once here, then kept current by the team table's own loads
    this.teamSize$ = this.adminService.teamSize$;
    this.adminService.getAdmins().subscribe({ error: err => console.warn('Could not count the admin team', err) });

    // Newest first (sorted by the server); filtered by admin, action and target
    this.auditLogs$ = this.adminService.getAuditLogs();
    this.auditLogChoices$ = this.auditLogs$.pipe(map(auditLogChoices));
    this.displayedAuditLogs$ = combineLatest([this.auditLogs$, this.auditLogFilter$]).pipe(
      map(([logs, filter]) => filterAuditLogs(logs, filter)));

    this.pendingCertificationRequests$ = this.adminService.pendingCertificationRequests$.pipe(
      map(requests => (requests || []).sort((a: any, b: any) =>
        new Date(a.processedAt || 0).getTime() - new Date(b.processedAt || 0).getTime()
      )));
    const ageRequests$ = this.adminService.pendingAgeVerifications$;
    this.certificationRows$ = combineLatest([this.pendingCertificationRequests$, ageRequests$, this.certificationFilter$]).pipe(
      map(([photo, age, filter]) => certificationRows(photo || [], age || [], filter))
    );
    this.certificationKindCounts$ = combineLatest([this.pendingCertificationRequests$, ageRequests$]).pipe(
      map(([photo, age]) => ({ photo: (photo || []).length, age: (age || []).length }))
    );

    this.services$ = this.adminService.services$;
    this.settings$ = this.adminService.settings$.pipe(
      tap(settings => this.settingsDraft = Object.fromEntries(settings.map(s => [s.key, s.value]))));
    this.zones$ = this.adminService.zones$;

    this.flatZones$ = this.zones$.pipe(
      map(zones => {
        if (!zones) return [];
        const parents = zones.filter(z => !z.parentId);
        const result: { id: number; name: string; level: number; parentId: number | null; childCount: number }[] = [];
        const byName = (a: { name: string }, b: { name: string }) => a.name.localeCompare(b.name);

        [...parents].sort(byName).forEach(parent => {
          const children = zones.filter(z => z.parentId === parent.id).sort(byName);
          result.push({ id: parent.id, name: parent.name, level: 0, parentId: parent.parentId ?? null, childCount: children.length });
          children.forEach(child => {
            result.push({ id: child.id, name: child.name, level: 1, parentId: parent.id, childCount: 0 });
          });
        });

        return result;
      })
    );
    this.visibleZones$ = combineLatest([this.flatZones$, this.expandedZones$, this.zoneSearch$]).pipe(
      map(([zones, expanded, text]) => searchZones(zones, expanded, text)));
    this.displayedServices$ = combineLatest([this.services$, this.serviceSearch$]).pipe(
      map(([services, text]) => searchServices(services || [], text)));

    this.submitCertification$.pipe(
      switchMap(({ requestId, approved, comment }) =>
        this.adminService.verifyCertification(requestId, approved, comment).pipe(
          tap(() => this.closeCertificationModal())
        )
      )
    ).subscribe({
      error: (err) => {
        console.error('Certification processing failed', err);
        alert(this.languageService.msg('admin_request_error'));
      }
    });

    this.reportsSummary$ = this.adminService.reportsSummary$;
    this.reportedProfiles$ = this.reportsSummary$.pipe(map(list => (list || []).filter(w => w.reportCount > 0)));
    this.allReports$ = this.reportsSummary$.pipe(map(flattenReports));

    this.totalReportsCount$ = this.reportsSummary$.pipe(
      map(list => (list || []).reduce((acc, curr) => acc + curr.reportCount, 0))
    );

    this.adminService.refreshReports();

    // Initial data load
    this.adminService.refreshUsers();
    this.adminService.refreshCertifications();
    this.adminService.refreshServices();
    this.adminService.refreshZones();
  }

  ngOnDestroy() {
    if (this.currentCertifRequestId) {
      this.adminService.unlockCertificationReview(this.currentCertifRequestId).subscribe();
    }
  }

  goBack() {
    this.location.back();
  }

  async setLocked(user: any, lockState: boolean) {
    try {
      await firstValueFrom(this.adminService.updateWorkerStatus(user.id, { locked: lockState }));
    } catch (err) {
      console.error('Lock change failed', err);
    }
  }

  async deleteUser(user:any){
    if (!confirm(this.languageService.msg('admin_delete_user_confirm', { name: user.username }))) return;
    try {
      await firstValueFrom(this.adminService.deleteUser(user.id));
    } catch (err) {
      console.error('User deletion failed', user.id, err);
    }
  }

  async openServiceModal() {
    const name = prompt(this.languageService.msg('admin_service_name_prompt'));
    if (!name || name.trim() === '') return;
    const description = prompt(this.languageService.msg('admin_service_desc_prompt')) || undefined;

    try {
      await firstValueFrom(this.adminService.updateService({
        name: name.trim(),
        description: description ? description.trim() : undefined
      }));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_service_exists' : 'admin_service_create_error'));
    }
  }

  // ── Inline editing (double click or Enter on a cell, like phpMyAdmin): Enter or leaving saves, Escape cancels ──

  readonly serviceNameMax = InputLimits.NAME_MAX;
  readonly serviceDescMax = InputLimits.DESCRIPTION_MAX;
  readonly zoneNameMax = InputLimits.NAME_MAX;
  editing: { kind: 'service-name' | 'service-desc' | 'zone'; id: number } | null = null;
  editValue = '';

  isEditing(kind: 'service-name' | 'service-desc' | 'zone', id: number): boolean {
    return this.editing?.kind === kind && this.editing.id === id;
  }

  startEdit(kind: 'service-name' | 'service-desc' | 'zone', id: number, value: string): boolean {
    this.editing = { kind, id };
    this.editValue = value;
    setTimeout(() => {
      const input = document.querySelector<HTMLInputElement>('input.inline-edit');
      input?.focus();
      input?.select();
    });
    return true;
  }

  cancelEdit(): void {
    this.editing = null;
  }

  /** item: the service or the zone of the edited cell. Called by Enter and by blur: only the first one saves. */
  async saveEdit(item: any): Promise<void> {
    const editing = this.editing;
    if (!editing || editing.id !== item.id) return;
    this.editing = null;
    const value = this.editValue.trim();
    try {
      if (editing.kind === 'zone') {
        if (!value || value === item.name) return;
        await firstValueFrom(this.adminService.updateRegion({ id: item.id, name: value, parentId: item.parentId }));
      } else if (editing.kind === 'service-name') {
        if (!value) { alert(this.languageService.msg('admin_service_name_empty')); return; }
        if (value === item.name) return;
        await firstValueFrom(this.adminService.updateService({ id: item.id, name: value, description: item.description ?? '' }));
      } else {
        if (value === (item.description ?? '')) return;
        await firstValueFrom(this.adminService.updateService({ id: item.id, name: item.name, description: value }));
      }
    } catch (err: any) {
      const zone = editing.kind === 'zone';
      alert(this.languageService.msg(err?.status === 409
        ? (zone ? 'admin_zone_exists' : 'admin_service_exists')
        : (zone ? 'admin_zone_update_error' : 'admin_service_update_error')));
    }
  }

  async deleteService(id: number) {
    if (confirm(this.languageService.msg('admin_service_delete_confirm'))) {
      try {
        await firstValueFrom(this.adminService.deleteService(id));
      } catch (err: any) {
        alert(this.languageService.msg('admin_service_delete_error'));
      }
    }
  }

  async openZoneModal(parentId: number | null = null) {
    const title = this.languageService.msg(parentId ? 'admin_zone_child_prompt' : 'admin_zone_parent_prompt');
    const name = prompt(title);
    if (!name || name.trim() === '') return;
    if (parentId !== null && !this.expandedZones.has(parentId)) this.toggleZone(parentId); // show the new child

    try {
      await firstValueFrom(this.adminService.updateRegion({
        name: name.trim(),
        ...(parentId !== null ? { parentId } : {})
      }));
    } catch (err: any) {
      alert(this.languageService.msg(err?.status === 409 ? 'admin_zone_exists' : 'admin_zone_create_error'));
    }
  }

  async deleteZone(id: number) {
    if (confirm(this.languageService.msg('admin_zone_delete_confirm'))) {
      try {
        await firstValueFrom(this.adminService.deleteRegion(id));
      } catch (err: any) {
        alert(this.languageService.msg(err?.status === 409 ? 'admin_zone_in_use' : 'admin_zone_delete_error'));
      }
    }
  }

  // ── Certifications handled from the row ──
  readonly referenceImages = referenceImages;
  readonly profileImages = profileImages;
  rowBusy = false;
  viewerUrls: string[] | null = null;
  viewerIndex = 0;
  viewerCaptions: string[] = [];

  /** Caption of the i-th image of the row (reference images first, then the profile photos). */
  rowCaption(row: CertificationRow, i: number): string {
    const references = referenceImages(row).length;
    if (i >= references) return this.languageService.msg('age_review_profile_photos');
    if (row.kind === 'photo') return this.languageService.msg('certification_photo');
    return this.languageService.msg(i === 0 ? 'age_cert_document' : 'age_cert_selfie');
  }

  /** Arrows of the profile photos strip: one view further or back. */
  scrollThumbs(strip: HTMLElement, direction: 1 | -1) {
    strip.scrollBy({ left: direction * strip.clientWidth * 0.8, behavior: 'smooth' });
  }

  openRowImages(row: CertificationRow, index: number) {
    const urls = rowImages(row);
    this.viewerCaptions = urls.map((_, i) => `${row.username} · ${this.rowCaption(row, i)}`);
    this.viewerIndex = index;
    this.viewerUrls = urls;
  }

  private readonly today = new Date().toISOString().slice(0, 10);

  declaredIsMinor(declared: string): boolean {
    return birthdateCheck(declared, declared, this.today).state === 'minor';
  }

  /** Age: accepted from the row only with a declared adult birthdate (otherwise the modal, to type the right one). */
  canAcceptRow(row: CertificationRow): boolean {
    if (row.kind === 'photo') return true;
    const declared = row.request.declaredBirthdate;
    return !!declared && birthdateCheck(declared, declared, this.today).canApprove;
  }

  async acceptRow(row: CertificationRow) {
    if (this.rowBusy || !this.canAcceptRow(row)) return;
    const question = row.kind === 'age'
      ? this.languageService.msg('admin_cert_accept_age_confirm', { name: row.username, date: (row.request.declaredBirthdate ?? '').split('-').reverse().join('.') })
      : this.languageService.msg('admin_cert_accept_photo_confirm', { name: row.username, code: row.request.verificationCode ?? '' });
    if (!confirm(question)) return;
    await this.decideRow(row, true, '');
  }

  /** Refuse from the row: a small modal with the same ready-made reasons as the review modal of that kind. */
  async refuseRow(row: CertificationRow) {
    if (this.rowBusy) return;
    const modal = await this.modalController.create({
      component: RefusalModalComponent,
      componentProps: {
        title: `${this.languageService.msg('admin_cert_refuse')} — ${row.username}`,
        reasons: row.kind === 'age' ? AGE_REFUSAL_REASONS : PHOTO_REFUSAL_REASONS,
      },
      cssClass: 'refusal-modal',
    });
    await modal.present();
    const { data, role } = await modal.onWillDismiss<string>();
    if (role !== 'refuse' || !data?.trim()) return;
    await this.decideRow(row, false, data.trim());
  }

  private async decideRow(row: CertificationRow, approved: boolean, reason: string) {
    this.rowBusy = true;
    try {
      if (row.kind === 'age') {
        await this.adminService.decideAgeVerification(row.id, approved
          ? { approved: true, documentBirthdate: row.request.declaredBirthdate ?? undefined }
          : { approved: false, comment: reason });
      } else {
        await firstValueFrom(this.adminService.verifyCertification(row.id, approved, reason));
      }
    } catch (err) {
      console.error('Could not decide the certification', err);
      alert(this.languageService.msg((err as { status?: number })?.status === 409 ? 'admin_request_locked' : 'admin_action_error'));
    } finally {
      this.rowBusy = false;
    }
  }

  openCertificationRow(row: CertificationRow) {
    if (row.kind === 'photo') this.openCertificationModal(row.request);
    else this.openAgeReview(row.request);
  }

  /** Age verification: locked for this admin while the review is open (released when closed without a decision). */
  async openAgeReview(request: AgeVerificationRequest) {
    const tokenData = this.authService.getDecodedToken();
    const currentAdminId = tokenData?.id || tokenData?.userId;
    if (request.underReview && request.lockedByAdminId && request.lockedByAdminId !== currentAdminId) {
      alert(this.languageService.msg('admin_request_locked'));
      return;
    }
    try {
      const locked = await this.adminService.lockAgeVerification(request.id);
      const modal = await this.modalController.create({
        component: AgeReviewModalComponent,
        componentProps: { request: locked },
        cssClass: 'age-review-modal'
      });
      await modal.present();
    } catch (err) {
      console.error('Could not open the age verification', err);
      alert(this.languageService.msg('admin_request_locked'));
    }
  }

  async openCertificationModal(request: CertificationRequest) {
    const tokenData = this.authService.getDecodedToken();
    const currentAdminId = tokenData?.id || tokenData?.userId;
    const isLockedByOther = request.underReview && request.lockedByAdminId && request.lockedByAdminId !== currentAdminId;

    if (isLockedByOther) {
      alert(this.languageService.msg('admin_request_locked'));
      return;
    }

    this.currentCertifRequestId = request.id;
    this.adminComment = '';
    this.certifReadOnly = false;

    try {
      await firstValueFrom(this.adminService.lockCertificationReview(request.id, true));
      await this.showCertification(request);
    } catch (err) {
      console.error('Could not lock or load the request', err);
      alert(this.languageService.msg('admin_request_open_error'));
      this.currentCertifRequestId = null;
    }
  }

  /**
   * From the users table: a request waiting for an admin opens for review (locked, like in the certifications tab);
   * an approved or refused one opens read-only, with the refusal reason.
   */
  async openUserCertification(user: AdminUser) {
    try {
      const workerDetails = await firstValueFrom(this.adminService.getWorkerPrivateProfile(user.id));
      const request = workerDetails.certificationRequest;
      if (!request) {
        alert(this.languageService.msg('admin_request_open_error'));
        return;
      }
      if (request.status === 'PENDING_APPROVAL') {
        await this.openCertificationModal(request);
        return;
      }
      this.currentCertifRequestId = null;
      this.adminComment = '';
      this.certifReadOnly = true;
      await this.showCertification(request, workerDetails);
    } catch (err) {
      console.error('Could not load the certification', err);
      alert(this.languageService.msg('admin_request_open_error'));
    }
  }

  /** Loads the private photo and opens the certification modal. */
  private async showCertification(request: CertificationRequest, details?: WorkerPrivateProfile) {
    const workerDetails = details ?? await firstValueFrom(this.adminService.getWorkerPrivateProfile(request.workerId));
    const formattedCertifUrl = await this.adminService.loadCertificationPhoto(request.certificationPhotoUrl);
    this.certificationObjectUrl = formattedCertifUrl.startsWith('blob:') ? formattedCertifUrl : null;

    this.selectedWorkerDetails = {
      ...workerDetails,
      certificationRequest: workerDetails.certificationRequest
        ? { ...workerDetails.certificationRequest, certificationPhotoUrl: formattedCertifUrl }
        : workerDetails.certificationRequest,
      certificationRequestId: request.id,
      verificationCode: request.verificationCode,
      certificationPhotoUrl: formattedCertifUrl
    } as any;

    const galleryUrls = (workerDetails.photos || []).map(p => p.mainThumbUrl);
    this.certificationPreviewList = [formattedCertifUrl, ...galleryUrls];

    this.isCertifModalOpen = true;
  }

  async closeCertificationModal() {
    if (this.currentCertifRequestId) {
      try {
        await firstValueFrom(this.adminService.unlockCertificationReview(this.currentCertifRequestId));
      } catch (err) {
        console.error('Could not unlock the request', err);
      }
    }

    this.isCertifModalOpen = false;
    this.certifReadOnly = false;
    this.selectedWorkerDetails = null;
    if (this.certificationObjectUrl) {
      URL.revokeObjectURL(this.certificationObjectUrl);
      this.certificationObjectUrl = null;
    }
    this.currentCertifRequestId = null;
    this.adminComment = '';
  }

  /** The advertiser's profile from the certification modal: the review is released first (another admin may take it). */
  async openCertifiedProfile() {
    const id = this.selectedWorkerDetails?.id;
    if (!id) return;
    await this.closeCertificationModal();
    this.viewProfile({ id, role: UserRole.WORKER });
  }

    submitCertificationReview(approved: boolean) {
    const requestId = this.currentCertifRequestId || (this.selectedWorkerDetails as any)?.certificationRequestId;

    if (!requestId) {
      alert(this.languageService.msg('admin_request_missing_id'));
      return;
    }

    const comment = this.adminComment.trim();

    if (!approved && !comment) {
      alert(this.languageService.msg('admin_comment_required'));
      return;
    }

    this.submitCertification$.next({ requestId, approved, comment });
  }

  openImagePreview(url: string, allImages: string[] = []) {
    this.activePreviewUrl = url;
    this.previewImagesList = allImages;
    this.previewIndex = allImages.indexOf(url);
  }

  closeImagePreview() {
    this.activePreviewUrl = null;
    this.previewImagesList = [];
    this.previewIndex = 0;
  }

  nextPreviewImage() {
    if (this.previewImagesList.length === 0) return;
    this.previewIndex = (this.previewIndex + 1) % this.previewImagesList.length;
    this.activePreviewUrl = this.previewImagesList[this.previewIndex];
  }

  prevPreviewImage() {
    if (this.previewImagesList.length === 0) return;
    this.previewIndex = (this.previewIndex - 1 + this.previewImagesList.length) % this.previewImagesList.length;
    this.activePreviewUrl = this.previewImagesList[this.previewIndex];
  }

  /** Reported advertisers whose reports are unfolded (reports tab, by profile). */
  expandedReports = new Set<string>();

  toggleReports(workerId: string) {
    if (this.expandedReports.has(workerId)) this.expandedReports.delete(workerId); else this.expandedReports.add(workerId);
  }

  /** Ban or lift the ban of a reported advertiser (a ban is confirmed first). */
  async banReportedWorker(item: AdminWorkerReport) {
    if (!item.banned && !confirm(this.languageService.msg('admin_ban_confirm', { name: item.workerUsername || item.workerEmail }))) return;
    await this.banUser({ id: item.workerId }, item.banned);
  }

  async lockReportedWorker(item: AdminWorkerReport) {
    await this.setLocked({ id: item.workerId }, !item.locked);
    this.adminService.refreshReports();
    this.adminService.refreshUsers();
  }

  /** A message to an account (a conversation in its messages, started by the admin). */
  async writeTo(userId: string, subjectKey: string) {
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

  /** The flag was not justified: the comment is public again. */
  async restoreFlaggedComment(c: FlaggedComment) {
    try {
      await this.adminService.restoreComment(c.id);
    } catch (err) {
      console.error('Could not restore the comment', err);
      alert(this.languageService.msg('admin_request_error'));
    }
  }

  /** The flag was justified: hidden for good (kept, so that its author cannot write another one there). */
  async rejectFlaggedComment(c: FlaggedComment) {
    if (!confirm(this.languageService.msg('flagged_comments_reject_confirm', { name: c.authorUsername }))) return;
    try {
      await this.adminService.rejectComment(c.id);
    } catch (err) {
      console.error('Could not refuse the comment', err);
      alert(this.languageService.msg('admin_request_error'));
    }
  }

  async dismissReport(reportId: number) {
    try {
      await firstValueFrom(this.adminService.dismissReport(reportId));
      this.adminService.refreshReports();
    } catch (err) {
      console.error('Could not dismiss the report', err);
      alert(this.languageService.msg('admin_report_dismiss_error'));
    }
  }

  async revokeCertification(user: any) {
    // 1. Ask for the reason
    const reason = prompt(this.languageService.msg('admin_revoke_prompt', { name: user.username }));


    if (!reason || reason.trim() === '') {
      alert(this.languageService.msg('admin_revoke_reason_required'));
      return;
    }

    try {
      // 3. Call the service with the id and the reason
      await firstValueFrom(this.adminService.revokeCertification(user.id, reason.trim()));
      this.adminService.refreshUsers();
      alert(this.languageService.msg('admin_revoke_success'));
    } catch (err) {
      console.error('Certification revocation failed', err);
      alert(this.languageService.msg('admin_revoke_error'));
    }
  }

  async banUser(worker: any, currentBannedState: boolean) {
    try {
      await firstValueFrom(this.adminService.updateWorkerStatus(worker.id, { banned: !currentBannedState }));
      this.adminService.refreshReports();
      this.adminService.refreshUsers();
    } catch (err) {
      console.error('Ban change failed', err);
    }
  }

  /** Translated reasons why this worker profile is not public (empty for other roles). */
  profileIssueLabels(user: AdminUser): string[] {
    return profileIssueKeys(user.profileIssues).map(key => this.languageService.msg(key));
  }

  viewProfile(user: any) {
    if (user.role === 'WORKER' || user.role === UserRole.WORKER) {
      this.router.navigate(['/profile'], {
        queryParams: { id: user.id },
        state: { from: this.router.url }
      });
    } else {
      alert(this.languageService.msg('admin_not_worker', { role: user.role }));
    }
  }
}
