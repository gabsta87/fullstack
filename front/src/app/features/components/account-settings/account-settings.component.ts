import { Component, Input, Output, EventEmitter, OnInit, ChangeDetectionStrategy, inject} from '@angular/core';
import { CommonModule } from '@angular/common';
import {
  IonButton,
  IonCol,
  IonGrid,
  IonInput,
  IonItem,
  IonLabel,
  IonRow,
  IonSpinner,
} from '@ionic/angular';
import { FormsModule } from '@angular/forms';
import {LanguageManagerService} from "../../services/language-manager.service";
import {AccountService, EmailChange} from "../../services/account-service";
import {WorkerAccountService} from "../../services/worker-account.service";
import {WorkerPrivateProfile} from "../../models/user.model";
import {AuthService} from '../../services/auth.service';
import {ContactChangeActions, ContactChangeComponent} from "../contact-change/contact-change.component";
@Component({
    selector: 'account-settings',
    imports: [CommonModule, IonButton, IonCol, IonGrid, IonInput, IonItem, IonLabel, IonRow, IonSpinner, FormsModule, ContactChangeComponent],
    templateUrl: './account-settings.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./account-settings.component.scss']
})
export class AccountSettingsComponent implements OnInit {
  @Input() initialEmail: string = '';
  /** Advertisers: their mobile number is changed here too, the same way as the email (code by SMS). */
  @Input() worker: WorkerPrivateProfile | null = null;
  /** Visitors and admins: the name that signs their reviews or messages (no password needed to change it). */
  @Input() initialUsername: string | null = null;
  /** Replaces the visitors' hint under the name (admins: their pseudonym signs their messages). */
  @Input() usernameHint: string | null = null;
  /** Replaces the message of a refused name (admins: never an address, never empty). */
  @Input() usernameInvalid: string | null = null;
  /** The new name, once the server accepted it. */
  /** Admins: a pseudonym is needed, the field is red until one is saved. */
  @Input() usernameRequired = false;
  @Output() usernameSaved = new EventEmitter<string>();

  username = '';
  usernameSaving = false;
  usernameMessage: { ok: boolean; text: string } | null = null;

  /** The account's address, and the new one waiting for its code. */
  email = '';
  pendingEmail: string | null = null;
  contactMessage = '';

  private readonly authService = inject(AuthService);

  readonly emailActions: ContactChangeActions = {
    send: async (value, password) => this.showEmail(await this.accountService.sendEmailCode(value, password)),
    confirm: async code => {
      this.showEmail(await this.accountService.confirmEmailCode(code));
      this.authService.reloadAccount(); // the header shows the address of the account
    },
    cancel: async () => this.showEmail(await this.accountService.cancelEmailCode()),
  };

  readonly phoneActions: ContactChangeActions = {
    send: async value => { await this.workerAccountService.sendPhoneCode(value, this.languageService.currentCode.toLowerCase()); },
    confirm: async code => { await this.workerAccountService.confirmPhoneCode(code); },
    cancel: async () => { await this.workerAccountService.cancelPhoneCode(); },
  };

  form = {
    password: '',
    confirmPassword: '',
    oldPassword: ''
  };

  errorMessage: string = '';
  successMessage: string = '';
  isSaving: boolean = false;

  constructor(
    protected languageService: LanguageManagerService,
    private accountService: AccountService,
    private workerAccountService: WorkerAccountService
  ) {}

  ngOnInit() {
    this.email = this.initialEmail;
    this.username = this.initialUsername ?? '';
    // A change asked for earlier may still wait for its code
    this.accountService.emailState().then(state => this.showEmail(state)).catch(() => {});
  }

  private showEmail(state: EmailChange): void {
    this.email = state.email;
    this.pendingEmail = state.pendingEmail ?? null;
    if (this.pendingEmail) this.contactMessage = '';
  }

  get usernameChanged(): boolean {
    return this.username.trim() !== (this.initialUsername ?? '').trim();
  }

  /**
   * Saved by itself when the field is left (no button). Server rules: 50 characters at most, not another account's
   * name (409); empty gives a visitor a new pseudonym, an admin needs one. value: the field's own value (ionChange
   * comes before the debounced model update).
   */
  async saveUsername(t: any, value?: string | null) {
    if (value != null) this.username = value;
    if (this.usernameSaving || !this.usernameChanged) return;
    this.usernameSaving = true;
    this.usernameMessage = null;
    try {
      const updated: any = await this.accountService.updateSettings({ username: this.username.trim() });
      this.initialUsername = updated?.username ?? this.username.trim();
      this.username = this.initialUsername ?? '';
      this.usernameMessage = { ok: true, text: t.account_settings?.username_saved };
      this.usernameSaved.emit(this.username);
    } catch (err: any) {
      this.usernameMessage = { ok: false, text: err?.status === 409
        ? t.account_settings?.username_taken
        : (err?.status === 400 ? (this.usernameInvalid || t.account_settings?.username_invalid) : (t.common?.error || 'Error')) };
    } finally {
      this.usernameSaving = false;
    }
  }

  /** Password change only (the email has its own block, changed with a code). */
  async submitForm(t: any) {
    this.errorMessage = '';
    this.successMessage = '';

    if (!this.form.password) {
      this.errorMessage = this.languageService.msg('password_new_required');
      return;
    }
    if (this.form.password !== this.form.confirmPassword) {
      this.errorMessage = t.auth?.password_mismatch;
      return;
    }

    this.isSaving = true;
    try {
      await this.accountService.updateSettings({ password: this.form.password, oldPassword: this.form.oldPassword });
      this.successMessage = t.account_settings?.success_update;
      this.form.password = '';
      this.form.confirmPassword = '';
      this.form.oldPassword = '';
    } catch (err: any) {
      this.errorMessage = err?.error?.error || err?.error?.message || t.common?.error || 'Error';
    } finally {
      this.isSaving = false;
    }
  }
}
