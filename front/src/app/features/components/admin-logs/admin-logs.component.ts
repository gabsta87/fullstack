import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {Select} from 'primeng/select';
import {TableModule} from 'primeng/table';
import {addIcons} from 'ionicons';
import {closeCircleOutline, searchOutline} from 'ionicons/icons';
import {map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminLog} from '../../models/common.model';
import {UserRole} from '../../models/roles';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';
import {auditLogChoices, AuditLogFilter, EMPTY_AUDIT_LOG_FILTER} from '../../utils/audit-log-filter';
import {reportIdOfLog} from '../../utils/reports';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/**
 * Logs tab of the admin dashboard: every admin action (newest first), filtered by admin, action, target and days.
 * The target of a line opens where it can be acted on: an advertiser's profile, an account in the users table,
 * a report in the reports tab.
 */
@Component({
  selector: 'admin-logs',
  templateUrl: './admin-logs.component.html',
  styleUrls: ['./admin-logs.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, InputTextModule, Select, TableModule]
})
export class AdminLogsComponent {
  /** Admins, actions and target kinds found in the log: the options of its filters. */
  readonly auditLogChoices$: Observable<ReturnType<typeof auditLogChoices>>;
  readonly emptyAuditLogFilter = EMPTY_AUDIT_LOG_FILTER;
  readonly reportIdOfLog = reportIdOfLog;
  readonly adminDateTime = ADMIN_DATE_TIME;

  constructor(protected ctx: AdminDashboardContext, adminService: AdminService,
              protected languageService: LanguageManagerService) {
    addIcons({ closeCircleOutline, searchOutline });
    this.auditLogChoices$ = adminService.getAuditLogs().pipe(map(auditLogChoices));
  }

  setAuditLogFilter(change: Partial<AuditLogFilter>): void {
    this.ctx.auditLogFilter$.next({ ...this.ctx.auditLogFilter$.value, ...change });
  }

  isAccountTarget(log: AdminLog): boolean {
    return !!log.targetId && ['WORKER', 'CLIENT', 'ADMIN', 'SUPER_ADMIN'].includes(log.targetType ?? '');
  }

  /** An advertiser opens their profile (moderation is there); any other account is found in the users table. */
  openLogTarget(log: AdminLog) {
    if (!log.targetId) return;
    if (log.targetType === UserRole.WORKER) {
      this.ctx.viewProfile({ id: log.targetId, role: UserRole.WORKER });
    } else {
      this.ctx.showUserInTable(log.targetEmail || log.targetLabel || '');
    }
  }
}
