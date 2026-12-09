import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {Observable, tap} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminSetting} from '../../models/common.model';
import {changedSettings, settingsError} from '../../utils/settings-form';
import {AdminDirectoryConfigComponent} from '../admin-directory-config/admin-directory-config.component';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/** Settings tab of the admin dashboard: the site's variables (read by every admin, changed with the SITE right) and the directory's address. */
@Component({
  selector: 'admin-settings',
  templateUrl: './admin-settings.component.html',
  styleUrls: ['./admin-settings.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, InputTextModule, AdminDirectoryConfigComponent]
})
export class AdminSettingsComponent {
  readonly settings$: Observable<AdminSetting[]>;
  /** Values being edited; reset whenever the stored settings change (here or by another admin). */
  settingsDraft: Record<string, number | null> = {};
  settingsSaving = false;
  settingsMessage: { ok: boolean; text: string } | null = null;

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService,
              protected languageService: LanguageManagerService) {
    this.settings$ = this.adminService.settings$.pipe(
      tap(settings => this.settingsDraft = Object.fromEntries(settings.map(s => [s.key, s.value]))));
  }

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
}
