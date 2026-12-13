import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {
  checkmarkCircleOutline, informationCircleOutline, lockClosedOutline, searchOutline, star, starOutline, trashOutline
} from 'ionicons/icons';
import {DirectoryService} from '../../services/directory.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {
  DIRECTORY_CATEGORIES, DirectoryCategory, DirectoryLookup, DirectoryMyRating, DirectoryStatus
} from '../../models/directory.model';
import {
  categoriesAllowed, DIRECTORY_COMMENT_MAX, directoryErrorKey, DirectoryAction,
  normalizeDirectoryPhone, parseDirectoryPhone, positiveShare, ratingFormError, scoreTone
} from '../../utils/directory';
import {sanitizePhoneTyping} from '../../utils/input-limits';
import {formatPhone} from '../../utils/phone';
import {siteLanguageTag} from '../../interceptors/jwt.interceptor';

/**
 * "Directory" tab of the advertiser's profile management: look up a phone number and rate it.
 * The number is normalized in the browser (parseDirectoryPhone) and checked again by the backend.
 */
@Component({
  selector: 'app-directory',
  imports: [CommonModule, FormsModule, IonButton, IonIcon, IonSpinner],
  templateUrl: './directory.component.html',
  styleUrls: ['./directory.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class DirectoryComponent implements OnInit {

  readonly categories = DIRECTORY_CATEGORIES;
  readonly scores = [1, 2, 3, 4, 5];
  readonly commentMax = DIRECTORY_COMMENT_MAX;
  readonly scoreTone = scoreTone;

  status: DirectoryStatus | null = null;
  statusError: string | null = null;

  phoneInput = '';
  /** The number the result and the rating form are about (E.164), set by "Search" or "Rate". */
  current: { e164: string } | null = null;
  lookup: DirectoryLookup | null = null;
  mine: DirectoryMyRating | null = null;
  ratingOpen = false;

  score: number | null = null;
  selected: DirectoryCategory[] = [];
  comment = '';

  busy = false;
  errorKey: string | null = null;
  successKey: string | null = null;

  constructor(private directory: DirectoryService, public languageService: LanguageManagerService) {
    addIcons({checkmarkCircleOutline, informationCircleOutline, lockClosedOutline, searchOutline, star, starOutline, trashOutline});
  }

  ngOnInit(): void {
    this.loadStatus();
  }

  async loadStatus(): Promise<void> {
    try {
      this.status = await this.directory.status();
      this.statusError = null;
    } catch (err) {
      this.statusError = this.errorFor(err, 'status');
    }
  }

  // ── Phone number ──

  onPhoneTyping(value: string): void {
    this.phoneInput = sanitizePhoneTyping(value ?? '');
    this.errorKey = null;
    this.successKey = null;
  }

  get normalized(): string | null {
    return normalizeDirectoryPhone(this.phoneInput);
  }

  /** Message under the field saying how the number is read (Swiss, unknown country), null for a prefixed one. */
  get phoneReading(): string | null {
    const phone = parseDirectoryPhone(this.phoneInput);
    if (phone?.kind === 'swiss') return this.languageService.msg('directory_phone_swiss', { phone: formatPhone(phone.value) });
    if (phone?.kind === 'unknown_country') return this.languageService.msg('directory_phone_unknown_country', { phone: phone.value });
    return null;
  }

  get phoneInvalid(): boolean {
    return this.phoneInput.trim().length > 0 && !this.normalized;
  }

  /** The current number differs from the one typed: result and form belong to the old one. */
  get stale(): boolean {
    return !!this.current && this.current.e164 !== this.normalized;
  }

  get canWait(): boolean {
    return !!this.status?.nextRatingAt && new Date(this.status.nextRatingAt).getTime() > Date.now();
  }

  private async select(): Promise<boolean> {
    const e164 = this.normalized;
    if (!e164) return false;
    if (this.current?.e164 !== e164) {
      this.current = { e164 };
      this.lookup = null;
      this.mine = null;
      this.ratingOpen = false;
      this.resetForm(null);
    }
    return true;
  }

  async search(): Promise<void> {
    if (this.busy || !(await this.select()) || !this.current) return;
    this.busy = true;
    this.errorKey = this.successKey = null;
    this.ratingOpen = false;
    try {
      this.lookup = await this.directory.lookup(this.current.e164);
      this.mine = this.lookup.mine;
      this.resetForm(this.mine);
    } catch (err) {
      this.errorKey = this.errorFor(err, 'lookup');
      if ((err as HttpErrorResponse)?.status === 403) this.loadStatus();
    } finally {
      this.busy = false;
    }
  }

  /** Opens the rating form for the typed number (possible without access: a new rating opens it). */
  async openRating(): Promise<void> {
    if (!(await this.select())) return;
    this.ratingOpen = true;
    this.errorKey = this.successKey = null;
  }

  // ── Rating form ──

  private resetForm(rating: DirectoryMyRating | null): void {
    this.score = rating?.score ?? null;
    this.selected = rating ? [...rating.categories] : [];
    this.comment = rating?.comment ?? '';
  }

  setScore(score: number): void {
    this.score = score;
    if (!categoriesAllowed(score)) this.selected = [];
    this.errorKey = this.successKey = null;
  }

  categoriesAllowed(): boolean {
    return categoriesAllowed(this.score);
  }

  toggleCategory(category: DirectoryCategory): void {
    this.selected = this.selected.includes(category)
      ? this.selected.filter(c => c !== category)
      : [...this.selected, category];
    this.errorKey = this.successKey = null;
  }

  get formError(): string | null {
    return ratingFormError(this.score, this.selected, this.comment);
  }

  async save(): Promise<void> {
    if (this.busy || !this.current || this.formError || this.canWait || this.score === null) return;
    this.busy = true;
    this.errorKey = this.successKey = null;
    const comment = this.comment.trim() || null;
    try {
      this.status = await this.directory.rate({
        phone: this.current.e164, score: this.score, categories: this.selected, comment,
      });
      this.mine = { score: this.score, categories: [...this.selected], comment, date: new Date().toISOString(), hidden: false };
      this.successKey = 'directory_saved';
      await this.refreshResult();
    } catch (err) {
      this.errorKey = this.errorFor(err, 'rate');
      this.loadStatus();
    } finally {
      this.busy = false;
    }
  }

  async remove(): Promise<void> {
    if (this.busy || !this.current) return;
    if (!confirm(this.languageService.msg('directory_remove_confirm'))) return;
    this.busy = true;
    this.errorKey = this.successKey = null;
    try {
      await this.directory.remove(this.current.e164);
      this.mine = null;
      this.resetForm(null);
      this.successKey = 'directory_removed';
      await this.refreshResult();
    } catch (err) {
      this.errorKey = this.errorFor(err, 'remove');
    } finally {
      this.busy = false;
    }
  }

  /** The shown result includes one's own rating: reload it after a change (only when one is shown). */
  private async refreshResult(): Promise<void> {
    if (!this.lookup || !this.current) return;
    try {
      this.lookup = await this.directory.lookup(this.current.e164);
    } catch {
      this.lookup = null; // outdated: better hidden than wrong
    }
  }

  // ── Display helpers ──

  formatPhone(e164: string): string {
    return formatPhone(e164);
  }

  formatDate(iso: string | null | undefined, withTime = false): string {
    if (!iso) return '';
    const options: Intl.DateTimeFormatOptions = withTime
      ? { dateStyle: 'medium', timeStyle: 'short' }
      : { dateStyle: 'medium' };
    return new Intl.DateTimeFormat(siteLanguageTag(), options).format(new Date(iso));
  }

  positiveShare(lookup: DirectoryLookup): number | null {
    return positiveShare(lookup.positive, lookup.ratings);
  }

  /** Reasons sorted by count, most frequent first. */
  categoryCounts(lookup: DirectoryLookup): { category: DirectoryCategory; count: number }[] {
    return Object.entries(lookup.categories)
      .map(([category, count]) => ({ category: category as DirectoryCategory, count: count ?? 0 }))
      .sort((a, b) => b.count - a.count);
  }

  private errorFor(err: unknown, action: DirectoryAction): string {
    const status = (err as HttpErrorResponse)?.status;
    if (status === undefined || ![400, 403, 404, 429].includes(status)) console.warn('Directory request failed', err);
    return directoryErrorKey(status, action);
  }
}
