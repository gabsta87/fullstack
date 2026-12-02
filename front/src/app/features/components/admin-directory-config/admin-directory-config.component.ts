import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton} from '@ionic/angular';
import {InputTextModule} from 'primeng/inputtext';
import {DirectoryService} from '../../services/directory.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AuthService} from '../../services/auth.service';
import {DirectoryConfig} from '../../models/directory.model';

/** Mirror of InputLimits.DIRECTORY_URL_MAX (backend). */
const URL_MAX = 255;

/**
 * Address of the phone directory (Administration tab). Every admin sees it and whether the directory
 * answers; only super admins change it (the server key is sent to that address; the backend enforces it).
 */
@Component({
  selector: 'admin-directory-config',
  imports: [CommonModule, FormsModule, IonButton, InputTextModule],
  templateUrl: './admin-directory-config.component.html',
  styleUrls: ['./admin-directory-config.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminDirectoryConfigComponent implements OnInit {

  readonly urlMax = URL_MAX;

  config: DirectoryConfig | null = null;
  draft = '';
  saving = false;
  message: { key: string; ok: boolean } | null = null;

  constructor(private directory: DirectoryService, private auth: AuthService,
              public languageService: LanguageManagerService) {}

  get canEdit(): boolean {
    return this.auth.isSuperAdmin;
  }

  get changed(): boolean {
    return this.draft.trim() !== (this.config?.url ?? '');
  }

  /** Same rule as the backend (https only; it also refuses credentials, parameters and fragments). */
  get draftInvalid(): boolean {
    const url = this.draft.trim();
    return url.length > 0 && (url.length > URL_MAX || !/^https:\/\/[^\s/?#@]+(\/[^\s?#]*)?$/i.test(url));
  }

  async ngOnInit(): Promise<void> {
    try {
      this.config = await this.directory.config();
      this.draft = this.config.url ?? '';
    } catch (err) {
      console.warn('Could not load the directory address', err);
      this.message = { key: 'admin_request_error', ok: false };
    }
  }

  async save(): Promise<void> {
    if (!this.canEdit || this.saving || !this.changed || this.draftInvalid) return;
    this.saving = true;
    this.message = null;
    try {
      this.config = await this.directory.updateConfig(this.draft.trim() || null);
      this.draft = this.config.url ?? '';
      this.message = { key: 'admin_directory_config_saved', ok: true };
    } catch (err) {
      const status = (err as HttpErrorResponse)?.status;
      this.message = {
        key: status === 400 ? 'admin_directory_config_invalid'
          : status === 403 ? 'admin_directory_config_forbidden' : 'admin_request_error',
        ok: false,
      };
    } finally {
      this.saving = false;
    }
  }
}
