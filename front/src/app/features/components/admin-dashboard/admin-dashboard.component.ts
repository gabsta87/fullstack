import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonContent, IonHeader, IonLabel, IonSegment, IonSegmentButton, IonToolbar} from '@ionic/angular';
import {map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminUser} from '../../models/user.model';
import {GeographicZoneWithParent} from '../../models/filter.model';
import {Service} from '../../models/common.model';
import {PendingCounts} from '../../models/support.model';
import {HeaderComponent} from '../header/header.component';
import {AdminUsersComponent} from '../admin-users/admin-users.component';
import {AdminCertificationsComponent} from '../admin-certifications/admin-certifications.component';
import {AdminReportsComponent} from '../admin-reports/admin-reports.component';
import {AdminSupportComponent} from '../admin-support/admin-support.component';
import {AdminDirectoryComponent} from '../admin-directory/admin-directory.component';
import {AdminServicesComponent} from '../admin-services/admin-services.component';
import {AdminZonesComponent} from '../admin-zones/admin-zones.component';
import {AdminLegalComponent} from '../admin-legal/admin-legal.component';
import {AdminLogsComponent} from '../admin-logs/admin-logs.component';
import {AdminTeamComponent} from '../admin-team/admin-team.component';
import {AdminSettingsComponent} from '../admin-settings/admin-settings.component';
import {AdminDashboardContext} from './admin-dashboard.context';

/**
 * Admin dashboard: the tab bar (each tab with its count, red when items wait for an admin) and the open tab.
 * Each tab is its own component; what they share (kept filters, links between tabs, account actions) is in
 * AdminDashboardContext, provided here: one per visit of the dashboard.
 */
@Component({
  selector: 'app-admin-dashboard',
  imports: [CommonModule, FormsModule, IonContent, IonHeader, IonLabel, IonSegment, IonSegmentButton, IonToolbar,
    HeaderComponent, AdminUsersComponent, AdminCertificationsComponent, AdminReportsComponent, AdminSupportComponent,
    AdminDirectoryComponent, AdminServicesComponent, AdminZonesComponent, AdminLegalComponent, AdminLogsComponent,
    AdminTeamComponent, AdminSettingsComponent],
  providers: [AdminDashboardContext],
  templateUrl: './admin-dashboard.component.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrls: ['./admin-dashboard.component.scss']
})
export class AdminDashboardComponent implements OnInit {
  readonly users$: Observable<AdminUser[]>;
  readonly services$: Observable<Service[]>;
  readonly zones$: Observable<GeographicZoneWithParent[]>;
  readonly teamSize$: Observable<number | null>;
  /** Active reports of every advertiser (the reports tab adds the flagged comments). */
  readonly totalReportsCount$: Observable<number>;

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService,
              protected languageService: LanguageManagerService) {
    this.users$ = adminService.users$;
    this.services$ = adminService.services$;
    this.zones$ = adminService.zones$;
    this.teamSize$ = adminService.teamSize$;
    this.totalReportsCount$ = adminService.reportsSummary$.pipe(
      map(list => (list || []).reduce((total, worker) => total + worker.reportCount, 0)));
  }

  /** Messages, certifications and reports waiting for an admin: red badges on their tabs. */
  get pendingCounts$(): Observable<PendingCounts> {
    return this.adminService.pendingCounts$;
  }

  ngOnInit() {
    this.ctx.openFirstTab();
    // Team tab counter: loaded once here, then kept current by the team table's own loads
    this.adminService.getAdmins().subscribe({ error: err => console.warn('Could not count the admin team', err) });
    this.adminService.refreshReports();
    this.adminService.refreshUsers();
    this.adminService.refreshCertifications();
    this.adminService.refreshServices();
    this.adminService.refreshZones();
  }

  /** The red minors badge of the users tab: the tab, filtered on minors (not the plain click on the tab). */
  showMinors(event: Event): void {
    event.stopPropagation();
    this.ctx.showMinors();
  }
}
