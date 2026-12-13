import {ChangeDetectionStrategy, Component, ViewChild} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon} from '@ionic/angular';
import {Table, TableModule} from 'primeng/table';
import {InputTextModule} from 'primeng/inputtext';
import {Select} from 'primeng/select';
import {TagModule} from 'primeng/tag';
import {addIcons} from 'ionicons';
import {
  alertCircleOutline, archiveOutline, banOutline, closeCircleOutline, idCardOutline, lockClosedOutline, lockOpenOutline,
  mailOutline, optionsOutline, searchOutline, trashOutline
} from 'ionicons/icons';
import {ModalController} from '@ionic/angular';
import {IdentityDocumentsModalComponent} from '../identity-documents-modal/identity-documents-modal.component';
import {combineLatest, firstValueFrom, map, Observable, startWith} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminUser} from '../../models/user.model';
import {UserRole} from '../../models/roles';
import {
  certificationNeedsAction, EMPTY_USER_DATE_FILTER, filterUsersByDate, filterUsersByStatus, hasCertificationToOpen,
  isMinorUser, USER_STATUS_FILTERS
} from '../../utils/admin-users';
import {ADMIN_DATE} from '../../utils/admin-dates';
import {canManageAccount} from '../../utils/admin-rights';
import {profileIssueKeys} from '../../utils/error-messages';
import {loadUserColumns, saveUserColumns, USER_COLUMNS, UserColumn} from '../../utils/user-columns';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/** Users tab of the admin dashboard: every account, searched and filtered, with the moderation actions. */
@Component({
  selector: 'admin-users',
  templateUrl: './admin-users.component.html',
  styleUrls: ['./admin-users.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, TableModule, InputTextModule, Select, TagModule]
})
export class AdminUsersComponent {
  /** The users table: all accounts narrowed by the status and date filters (the role and search filters are the table's own). */
  readonly displayedUsers$: Observable<AdminUser[]>;
  readonly isMinorUser = isMinorUser;
  readonly certificationNeedsAction = certificationNeedsAction;
  readonly hasCertificationToOpen = hasCertificationToOpen;
  /** Dates of the dashboard: 31.12.2026. */
  readonly adminDate = ADMIN_DATE;
  /** Columns shown in the users table (the admin's choice, kept in this browser). */
  userColumns: UserColumn[] = loadUserColumns();

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService, private authService: AuthService,
              protected languageService: LanguageManagerService, private modalController: ModalController) {
    addIcons({ alertCircleOutline, archiveOutline, banOutline, closeCircleOutline, idCardOutline, lockClosedOutline,
      lockOpenOutline, mailOutline, optionsOutline, searchOutline, trashOutline });
    const reportedIds$ = this.adminService.reportsSummary$.pipe(
      map(list => new Set((list || []).filter(w => w.reportCount > 0).map(w => w.workerId))),
      startWith(new Set<string>())
    );
    this.displayedUsers$ = combineLatest([this.adminService.users$, reportedIds$, ctx.userStatusFilter$, ctx.userDateFilter$]).pipe(
      map(([users, reportedIds, filter, dates]) => filterUsersByDate(filterUsersByStatus(users || [], filter, reportedIds), dates))
    );
  }

  /** The table is created with the tab: the search and role kept by the dashboard (or asked by another tab) apply to it. */
  @ViewChild('dt') set usersTable(table: Table | undefined) {
    if (!table) return;
    const { usersSearch, selectedRole } = this.ctx;
    if (!usersSearch && !selectedRole) return;
    setTimeout(() => {
      if (usersSearch) table.filterGlobal(usersSearch, 'contains');
      if (selectedRole) table.filter(selectedRole, 'role', 'equals');
    });
  }

  get roleOptions() {
    const labels = this.languageService.currentLanguage$.value?.admin?.roles;
    return [
      { label: labels?.all, value: null },
      { label: labels?.admin, value: UserRole.ADMIN },
      { label: labels?.client, value: UserRole.CLIENT },
      { label: labels?.worker, value: UserRole.WORKER }
    ];
  }

  get userStatusOptions() {
    const labels = this.languageService.currentLanguage$.value?.admin?.users_tab?.status_filter;
    return USER_STATUS_FILTERS.map(value => ({ label: labels?.[value] ?? value, value }));
  }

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

  /** Clears the search and every filter of the users table. */
  clearUserFilters(table: Table): void {
    this.ctx.usersSearch = '';
    this.ctx.selectedRole = null;
    this.ctx.setUserStatusFilter(null);
    this.ctx.setUserDateFilter({ ...EMPTY_USER_DATE_FILTER });
    table.filterGlobal('', 'contains');
    table.filter(null, 'role', 'equals');
  }

  /** Ban, lock and delete are only offered on accounts the current admin may act on (see canManageAccount). */
  canManage(user: AdminUser): boolean {
    return canManageAccount(this.authService.getUser(), user);
  }

  /** Translated reasons why this worker profile is not public (empty for other roles). */
  profileIssueLabels(user: AdminUser): string[] {
    return profileIssueKeys(user.profileIssues).map(key => this.languageService.msg(key));
  }

  /** Deletes the account; an advertiser's is closed instead (identity documents kept 10 years). */
  async deleteUser(user: AdminUser) {
    const key = user.role === 'WORKER' ? 'admin_close_user_confirm' : 'admin_delete_user_confirm';
    if (!confirm(this.languageService.msg(key, { name: user.username || user.email }))) return;
    try {
      await firstValueFrom(this.adminService.deleteUser(user.id));
    } catch (err) {
      console.error('User deletion failed', user.id, err);
    }
  }

  async openIdentityDocuments(user: AdminUser) {
    const modal = await this.modalController.create({
      component: IdentityDocumentsModalComponent,
      componentProps: {workerId: user.id, name: user.username || user.email},
      cssClass: 'identity-documents-modal'
    });
    await modal.present();
  }

  async revokeCertification(user: AdminUser) {
    const reason = prompt(this.languageService.msg('admin_revoke_prompt', { name: user.username }));
    if (!reason || reason.trim() === '') {
      alert(this.languageService.msg('admin_revoke_reason_required'));
      return;
    }
    try {
      await firstValueFrom(this.adminService.revokeCertification(user.id, reason.trim()));
      this.adminService.refreshUsers();
      alert(this.languageService.msg('admin_revoke_success'));
    } catch (err) {
      console.error('Certification revocation failed', err);
      alert(this.languageService.msg('admin_revoke_error'));
    }
  }
}
