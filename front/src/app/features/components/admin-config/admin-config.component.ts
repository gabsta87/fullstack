import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonSpinner} from '@ionic/angular';
import {Observable, tap} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {ConfigGroup, ConfigGroupName, SiteConfig} from '../../models/common.model';
import {configChanged, configPayload, keepsSecret} from '../../utils/site-config-form';

/** What is being edited in one card. */
interface Draft {
  values: Record<string, string>;
  /** The admin's own password (production). */
  password: string;
  busy: 'save' | 'test' | 'reset' | null;
  message: { ok: boolean; text: string } | null;
  /** Stored values the draft started from. */
  stored: string;
}

/** Mail server, SMS provider and contact settings of the site, in the Settings tab (SITE right). */
@Component({
  selector: 'admin-config',
  templateUrl: './admin-config.component.html',
  styleUrls: ['./admin-config.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonButton, IonSpinner]
})
export class AdminConfigComponent {
  readonly config$: Observable<SiteConfig>;
  readonly ports = ['587', '465', '2525', '2587', '2465', '25'];
  drafts: Partial<Record<ConfigGroupName, Draft>> = {};

  readonly keepsSecret = keepsSecret;
  readonly configChanged = configChanged;

  constructor(private adminService: AdminService, protected languageService: LanguageManagerService) {
    this.config$ = this.adminService.siteConfig$.pipe(tap(config => config.groups.forEach(g => this.load(g))));
  }

  /** Values being typed stay, unless the stored ones changed (here or by another admin). */
  private load(group: ConfigGroup) {
    const stored = JSON.stringify([group.custom, group.values, group.secrets]);
    const current = this.drafts[group.group];
    if (current?.stored === stored) return;
    const empty = Object.fromEntries(Object.keys(group.secrets).map(key => [key, '']));
    this.drafts[group.group] = {
      values: { ...group.values, ...empty }, password: '', busy: current?.busy ?? null, message: current?.message ?? null, stored
    };
  }

  /** The usual encryption of the chosen port. */
  portChanged(draft: Draft) {
    draft.values['MAIL_SECURITY'] = ['465', '2465'].includes(draft.values['MAIL_PORT']) ? 'SSL' : 'STARTTLS';
  }

  save(group: ConfigGroup) {
    return this.run(group, 'save', 'admin_config_saved', async draft => {
      await this.adminService.saveConfig(group.group, configPayload(group, draft.values), draft.password);
      // Typed passwords do not stay in the page
      Object.keys(group.secrets).forEach(key => draft.values[key] = '');
    });
  }

  reset(group: ConfigGroup) {
    if (!confirm(this.languageService.msg('admin_config_reset_confirm'))) return;
    return this.run(group, 'reset', 'admin_config_reset_done',
      draft => this.adminService.resetConfig(group.group, draft.password));
  }

  test(group: ConfigGroup) {
    return this.run(group, 'test', 'admin_config_test_sent', draft => this.adminService.sendTestMail(configPayload(group, draft.values)));
  }

  private async run(group: ConfigGroup, action: 'save' | 'test' | 'reset', done: string, call: (draft: Draft) => Promise<void>) {
    const draft = this.drafts[group.group];
    if (!draft || draft.busy) return;
    draft.busy = action;
    draft.message = null;
    let message: Draft['message'];
    try {
      await call(draft);
      if (action !== 'test') draft.password = '';
      message = { ok: true, text: this.languageService.msg(done) };
    } catch (err: any) {
      message = { ok: false, text: this.errorText(err?.error?.reason, err?.error?.field) };
    }
    // The draft may have been replaced by the reloaded values
    const current = this.drafts[group.group]!;
    current.busy = null;
    current.message = message;
    draft.busy = null;
    draft.message = message;
  }

  private errorText(reason?: string, field?: string): string {
    const key = `admin_config_error_${reason}`;
    const label = field ? (this.languageService.currentLanguage$.value as any)?.admin?.config?.[field] ?? field : '';
    const text = this.languageService.msg(key, { field: label });
    return text === key ? this.languageService.msg('admin_config_error') : text;
  }
}
