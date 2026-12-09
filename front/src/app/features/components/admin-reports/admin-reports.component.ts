import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {TableModule} from 'primeng/table';
import {addIcons} from 'ionicons';
import {
  banOutline, checkmarkDoneOutline, chevronDownOutline, chevronForwardOutline, closeCircleOutline, eyeOutline, flag,
  lockClosedOutline, lockOpenOutline, mailOutline, personCircleOutline, searchOutline
} from 'ionicons/icons';
import {firstValueFrom, map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminWorkerReport, FlaggedComment, ReportRow} from '../../models/items.model';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';
import {filterReports, flattenReports, ReportFilter} from '../../utils/reports';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/**
 * Reports tab of the admin dashboard, in three views: the reported advertisers (pending reports, unfolded per
 * profile), every report (dismissed ones included, searchable), and the comments flagged by the advertisers.
 */
@Component({
  selector: 'admin-reports',
  templateUrl: './admin-reports.component.html',
  styleUrls: ['./admin-reports.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, InputTextModule, TableModule]
})
export class AdminReportsComponent {
  readonly reportedProfiles$: Observable<AdminWorkerReport[]>;
  readonly allReports$: Observable<ReportRow[]>;
  /** State buttons of the reports list (null: all), same look as the Messages tab. */
  readonly reportStatuses: ReportFilter['status'][] = ['PENDING', 'DISMISSED', null];
  readonly adminDateTime = ADMIN_DATE_TIME;

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService,
              protected languageService: LanguageManagerService) {
    addIcons({ banOutline, checkmarkDoneOutline, chevronDownOutline, chevronForwardOutline, closeCircleOutline, eyeOutline,
      flag, lockClosedOutline, lockOpenOutline, mailOutline, personCircleOutline, searchOutline });
    this.reportedProfiles$ = this.adminService.reportsSummary$.pipe(map(list => (list || []).filter(w => w.reportCount > 0)));
    this.allReports$ = this.adminService.reportsSummary$.pipe(map(flattenReports));
  }

  /** Items waiting for an admin: a badge on each view. */
  get pendingCounts$() {
    return this.adminService.pendingCounts$;
  }

  /** Comments flagged by the advertisers, waiting for an admin. */
  get flaggedComments$(): Observable<FlaggedComment[]> {
    return this.adminService.flaggedComments$;
  }

  filteredReports(rows: ReportRow[] | null): ReportRow[] {
    return filterReports(rows ?? [], this.ctx.reportFilter);
  }

  toggleReports(workerId: string) {
    const expanded = this.ctx.expandedReports;
    if (expanded.has(workerId)) expanded.delete(workerId); else expanded.add(workerId);
  }

  /** Ban or lift the ban of a reported advertiser (a ban is confirmed first). */
  async banReportedWorker(item: AdminWorkerReport) {
    if (!item.banned && !confirm(this.languageService.msg('admin_ban_confirm', { name: item.workerUsername || item.workerEmail }))) return;
    await this.ctx.banUser(item.workerId, item.banned);
  }

  async lockReportedWorker(item: AdminWorkerReport) {
    await this.ctx.setLocked(item.workerId, !item.locked);
    this.adminService.refreshReports();
    this.adminService.refreshUsers();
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
}
