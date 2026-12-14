import {ChangeDetectionStrategy, Component, EventEmitter, Input, Output} from '@angular/core';
import {AsyncPipe} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonInput, IonItem, IonLabel, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {alertCircleOutline, shieldCheckmark, timeOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {ContactKind, contactErrorKey, typedCode} from '../../utils/contact-change';
import {formatPhone, parsePhone, phoneReading} from '../../utils/phone';
import {InputLimits, sanitizePhone, sanitizePhoneTyping} from '../../utils/input-limits';

/** What the page does with the server; each call rejects with the server's refusal ({reason, attemptsLeft}). */
export interface ContactChangeActions {
  send(value: string, password: string): Promise<void>;
  confirm(code: string): Promise<void>;
  cancel(): Promise<void>;
}

/**
 * The email address or the mobile number of the account, changed the same way: the new value gets a code, and
 * replaces the current one only once the code is typed (a typo never sends anything else than one code). Shows the
 * current value, then, while a change waits, the new one with the field for its code.
 */
@Component({
  selector: 'app-contact-change',
  imports: [AsyncPipe, FormsModule, IonButton, IonIcon, IonInput, IonItem, IonLabel, IonSpinner],
  templateUrl: './contact-change.component.html',
  styleUrls: ['./contact-change.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class ContactChangeComponent {
  @Input({required: true}) kind!: ContactKind;
  /** The current value (stored form), null when there is none yet. */
  @Input() current: string | null = null;
  /** The current value was confirmed with a code (the phone; an email address always was). */
  @Input() verified = true;
  /** Required (the advertisers' phone, to publish): shown in red while there is none. */
  @Input() required = false;
  /** The new value waiting for its code. */
  @Input() pending: string | null = null;
  @Input({required: true}) actions!: ContactChangeActions;
  /** Shown once a change is confirmed. */
  @Output() changed = new EventEmitter<void>();

  editing = false;
  value = '';
  password = '';
  code = '';
  busy = false;
  errorKey: string | null = null;
  errorParams: Record<string, string> = {};
  /** For the email: the password is asked again to get a new code. */
  askPasswordAgain = false;

  protected readonly InputLimits = InputLimits;

  constructor(protected languageService: LanguageManagerService) {
    addIcons({alertCircleOutline, shieldCheckmark, timeOutline});
  }

  /** Nothing yet and nothing waiting, though required. */
  get missing(): boolean {
    return this.required && !this.current && !this.pending;
  }

  get needsPassword(): boolean {
    return this.kind === 'email';
  }

  show(value: string | null): string {
    if (!value) return '';
    return this.kind === 'phone' ? formatPhone(value) : value;
  }

  /** How the number typed is read (Swiss, unknown country), under the field. */
  get phoneReading(): string | null {
    if (this.kind !== 'phone') return null;
    const reading = phoneReading(parsePhone(this.value));
    return reading ? this.languageService.msg(reading.key, {phone: reading.phone}) : null;
  }

  /** The value typed, in the stored form. */
  private get typedValue(): string {
    if (this.kind === 'phone') return parsePhone(this.value)?.value ?? sanitizePhone(this.value ?? '');
    return (this.value ?? '').trim();
  }

  startEditing(): void {
    this.editing = true;
    this.value = '';
    this.password = '';
    this.errorKey = null;
  }

  stopEditing(): void {
    this.editing = false;
    this.askPasswordAgain = false;
    this.value = '';
    this.password = '';
    this.errorKey = null;
  }

  async onPhoneInput(event: CustomEvent): Promise<void> {
    const input = event.target as HTMLIonInputElement;
    const raw = String((event as any).detail?.value ?? '');
    const cleaned = sanitizePhoneTyping(raw);
    this.value = cleaned;
    if (cleaned !== raw) {
      // ion-input does not re-render when the cleaned value did not change since the previous keystroke
      input.value = cleaned;
      const native = await input.getInputElement();
      native.value = cleaned;
    }
  }

  /** Sends a code to the value typed (the button, never on leaving the field: no code for a half-typed value). */
  async send(): Promise<void> {
    const value = this.askPasswordAgain ? (this.pending ?? '') : this.typedValue;
    if (!value || this.busy) return;
    if (this.needsPassword && !this.password) {
      this.errorKey = 'email_err_PASSWORD_REQUIRED';
      return;
    }
    await this.request(async () => {
      await this.actions.send(value, this.password);
      this.code = '';
      this.editing = false;
      this.askPasswordAgain = false;
      this.value = '';
      // Kept while the code waits: a new code for the email needs it again
      if (!this.needsPassword) this.password = '';
    });
  }

  /** The phone's current number, not confirmed yet: its code is asked for directly. */
  async verifyCurrent(): Promise<void> {
    if (!this.current || this.busy) return;
    await this.request(async () => {
      await this.actions.send(this.current!, '');
      this.code = '';
    });
  }

  /** A new code for the waiting value; the email needs the password again when it was not kept. */
  async resend(): Promise<void> {
    if (!this.pending || this.busy) return;
    if (this.needsPassword && !this.password) {
      this.askPasswordAgain = true;
      this.errorKey = null;
      return;
    }
    await this.request(async () => {
      await this.actions.send(this.pending!, this.password);
      this.code = '';
    });
  }

  async confirm(): Promise<void> {
    const code = typedCode(this.code);
    if (!code) {
      this.errorKey = 'phone_err_CODE_FORMAT';
      return;
    }
    if (this.busy) return;
    await this.request(async () => {
      await this.actions.confirm(code);
      this.code = '';
      this.password = '';
      this.changed.emit();
    });
  }

  async cancel(): Promise<void> {
    await this.request(async () => {
      await this.actions.cancel();
      this.code = '';
      this.password = '';
      this.askPasswordAgain = false;
    });
  }

  private async request(action: () => Promise<void>): Promise<void> {
    this.busy = true;
    this.errorKey = null;
    try {
      await action();
    } catch (err) {
      const error = (err as HttpErrorResponse)?.error;
      const reason = typeof error?.reason === 'string' ? error.reason : null;
      this.errorKey = contactErrorKey(this.kind, reason, key => this.languageService.has(key));
      this.errorParams = {n: String(error?.attemptsLeft ?? '')};
    } finally {
      this.busy = false;
    }
  }
}
