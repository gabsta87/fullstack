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
import {pairingCodeValid, pairingErrorKey} from '../../utils/directory';
import {AdminRight} from '../../models/roles';

/** Mirror of InputLimits.DIRECTORY_URL_MAX (backend). */
const URL_MAX = 255;

/**
 * Address of the phone directory and pairing (Administration tab), for admins with the SITE right. A new address drops the
 * paired key, so the key never follows it; with DIRECTORY_API_KEY set it would, so only super admins change
 * the address then (the backend enforces it). Pairing: the directory writes a one-time code in its logs; with
 * it, Venus gives the directory a key of its own (never shown here).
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
  code = '';
  saving = false;
  message: { key: string; ok: boolean } | null = null;
  /** Result of the last pairing or key renewal, shown next to its button. */
  pairMessage: { key: string; ok: boolean } | null = null;
  /** Pairing again at the same address (after `reset-pairing` on the directory). */

  constructor(private directory: DirectoryService, private auth: AuthService,
              public languageService: LanguageManagerService) {}

  /** The SITE right; with DIRECTORY_API_KEY set, super admins only (the fixed key would follow the address). */
  get canEdit(): boolean {
    return this.auth.hasRight(AdminRight.SITE) && (!this.config?.keyFromEnvironment || this.auth.isSuperAdmin);
  }

  /** Why the address is read-only: no SITE right, or the key of DIRECTORY_API_KEY. */
  get readOnlyReason(): string {
    return this.auth.hasRight(AdminRight.SITE) ? 'config_super_admin_only' : 'config_site_only';
  }

  get changed(): boolean {
    return this.draft.trim() !== (this.config?.url ?? '');
  }

  /**
   * Same rule as the backend (https, or http on a local test stack; no credentials, parameters or fragments).
   * Only a typed address is checked: the saved one was accepted by the server and keeps working.
   */
  get draftInvalid(): boolean {
    if (!this.changed) return false;
    const url = this.draft.trim();
    const scheme = this.config?.httpAllowed ? 'https?' : 'https';
    return url.length > 0
      && (url.length > URL_MAX || !new RegExp(`^${scheme}:\\/\\/[^\\s/?#@]+(\\/[^\\s?#]*)?$`, 'i').test(url));
  }

  get codeValid(): boolean {
    return pairingCodeValid(this.code);
  }

  /**
   * The pairing form: unpaired, a new address typed (it will have to be paired), or the directory refuses our key
   * (it was reset): only then does it ask for a new code. A directory that accepts the key never asks for one.
   */
  get showPairing(): boolean {
    return this.canEdit && !!this.config && !this.config.keyFromEnvironment
      && (!this.config.pairedAt || this.changed || this.config.keyAccepted === false);
  }

  /** A valid address to pair with. */
  get canPair(): boolean {
    return this.showPairing && this.draft.trim().length > 0 && !this.draftInvalid;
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
    this.pairMessage = null;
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

  async pair(): Promise<void> {
    if (!this.canPair || !this.codeValid || this.saving) return;
    await this.run(async () => {
      this.config = await this.directory.pair(this.draft.trim(), this.code.trim());
      this.draft = this.config.url ?? '';
      this.code = '';
      return 'admin_directory_paired';
    });
  }

  async renewKey(): Promise<void> {
    if (!this.canEdit || !this.config?.pairedAt || this.saving) return;
    await this.run(async () => {
      this.config = await this.directory.renewKey();
      return 'admin_directory_key_renewed';
    });
  }

  private async run(action: () => Promise<string>): Promise<void> {
    this.saving = true;
    this.message = null;
    this.pairMessage = null;
    try {
      this.pairMessage = { key: await action(), ok: true };
    } catch (err) {
      this.pairMessage = { key: pairingErrorKey((err as HttpErrorResponse)?.status), ok: false };
    } finally {
      this.saving = false;
    }
  }
}
