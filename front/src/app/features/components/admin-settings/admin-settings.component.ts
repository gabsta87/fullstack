import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonIcon, IonToggle, ToggleCustomEvent} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {flaskOutline} from 'ionicons/icons';
import {InputTextModule} from 'primeng/inputtext';
import {Observable, tap} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminSetting} from '../../models/common.model';
import {changedSettings, settingsError, siteSettings, testSettings} from '../../utils/settings-form';
import {AdminConfigComponent} from '../admin-config/admin-config.component';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/** Settings tab of the admin dashboard: the site's variables (read by every admin, changed with the SITE right) */
@Component({
  selector: 'admin-settings',
  templateUrl: './admin-settings.component.html',
  styleUrls: ['./admin-settings.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonIcon, IonToggle, InputTextModule, AdminConfigComponent]
})
export class AdminSettingsComponent {
  readonly settings$: Observable<AdminSetting[]>;
  /** Values being edited; each one is reset when its stored value changes (here or by another admin). */
  settingsDraft: Record<string, number | null> = {};
  private stored: Record<string, number> = {};
  settingsSaving = false;
  settingsMessage: { ok: boolean; text: string } | null = null;

  testSaving = false;
  testError: string | null = null;

  readonly siteSettings = siteSettings;
  readonly testSettings = testSettings;

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService,
              protected languageService: LanguageManagerService) {
    addIcons({flaskOutline});
    this.settings$ = this.adminService.settings$.pipe(
      tap(settings => {
        // Values being typed stay, unless the stored one changed (saving a test setting reloads them all)
        this.settingsDraft = Object.fromEntries(settings.map(s =>
          [s.key, this.stored[s.key] === s.value ? this.settingsDraft[s.key] : s.value]));
        this.stored = Object.fromEntries(settings.map(s => [s.key, s.value]));
      }));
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

  /** A test setting is saved at once; refused, the switch goes back to the stored value. */
  async toggleTest(setting: AdminSetting, event: Event) {
    const toggle = (event as ToggleCustomEvent).detail;
    const value = toggle.checked ? 1 : 0;
    if (value === setting.value || this.testSaving) return;
    this.testSaving = true;
    this.testError = null;
    try {
      await this.adminService.updateSettings({ [setting.key]: value });
    } catch (err) {
      console.error('Could not save the test setting', err);
      (event.target as HTMLIonToggleElement).checked = setting.value === 1;
      this.testError = this.languageService.msg('admin_settings_error');
    } finally {
      this.testSaving = false;
    }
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
