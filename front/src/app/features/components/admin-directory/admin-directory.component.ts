import {ChangeDetectionStrategy, Component, EventEmitter, OnInit, Output} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {
  arrowForwardOutline, callOutline, closeOutline, eyeOffOutline, eyeOutline, openOutline, personOutline, refreshOutline, trashOutline
} from 'ionicons/icons';
import {DirectoryService} from '../../services/directory.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {DirectoryAdminRating, DirectoryAuthor, DirectoryRatingFilter} from '../../models/directory.model';
import {DIRECTORY_HIDE_REASON_MAX, scoreTone} from '../../utils/directory';
import {siteLanguageTag} from '../../interceptors/jwt.interceptor';

export type HiddenFilter = 'all' | 'visible' | 'hidden';

/**
 * Moderation of the phone directory: ratings with their author's account (newest change first),
 * all ratings of one advertiser or of one number, hide (with a reason) / show again / delete.
 * Every action is written in the admin log by the backend.
 */
@Component({
  selector: 'admin-directory',
  imports: [CommonModule, FormsModule, IonButton, IonIcon, IonSpinner],
  templateUrl: './admin-directory.component.html',
  styleUrls: ['./admin-directory.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminDirectoryComponent implements OnInit {

  /** An account to show in the users table (email, or id when the email is unknown). */
  @Output() showUser = new EventEmitter<string>();

  readonly pageSize = 50;
  readonly hiddenFilters: HiddenFilter[] = ['all', 'visible', 'hidden'];
  readonly scoreTone = scoreTone;

  hiddenFilter: HiddenFilter = 'all';
  author: DirectoryAuthor | null = null;
  entryId: number | null = null;
  page = 0;

  items: DirectoryAdminRating[] | null = null;
  total = 0;
  busy = false;
  errorKey: string | null = null;

  constructor(private directory: DirectoryService, public languageService: LanguageManagerService) {
    addIcons({arrowForwardOutline, callOutline, closeOutline, eyeOffOutline, eyeOutline, openOutline, personOutline, refreshOutline, trashOutline});
  }

  ngOnInit(): void {
    this.load();
  }

  get filter(): DirectoryRatingFilter {
    return {
      workerId: this.author?.id,
      entryId: this.entryId ?? undefined,
      hidden: this.hiddenFilter === 'all' ? undefined : this.hiddenFilter === 'hidden',
    };
  }

  get pageCount(): number {
    return Math.max(1, Math.ceil(this.total / this.pageSize));
  }

  async load(): Promise<void> {
    this.busy = true;
    this.errorKey = null;
    try {
      const result = await this.directory.ratings(this.filter, this.page, this.pageSize);
      this.items = result.items;
      this.total = result.total;
    } catch (err) {
      this.items = [];
      this.total = 0;
      this.errorKey = this.errorFor(err);
    } finally {
      this.busy = false;
    }
  }

  setHidden(filter: HiddenFilter): void {
    this.hiddenFilter = filter;
    this.page = 0;
    this.load();
  }

  byAuthor(author: DirectoryAuthor): void {
    this.author = author;
    this.page = 0;
    this.load();
  }

  byNumber(entryId: number): void {
    this.entryId = entryId;
    this.page = 0;
    this.load();
  }

  clearAuthor(): void {
    this.author = null;
    this.page = 0;
    this.load();
  }

  clearNumber(): void {
    this.entryId = null;
    this.page = 0;
    this.load();
  }

  goTo(page: number): void {
    if (page < 0 || page >= this.pageCount || page === this.page) return;
    this.page = page;
    this.load();
  }

  async hide(rating: DirectoryAdminRating): Promise<void> {
    const reason = prompt(this.languageService.msg('admin_directory_hide_prompt'));
    if (reason === null) return;
    await this.act(() => this.directory.hide(rating.id, reason.trim().slice(0, DIRECTORY_HIDE_REASON_MAX) || null), rating);
  }

  async unhide(rating: DirectoryAdminRating): Promise<void> {
    await this.act(() => this.directory.unhide(rating.id), rating);
  }

  async remove(rating: DirectoryAdminRating): Promise<void> {
    if (!confirm(this.languageService.msg('admin_directory_delete_confirm'))) return;
    this.busy = true;
    try {
      await this.directory.delete(rating.id);
      await this.load();
    } catch (err) {
      alert(this.languageService.msg(this.errorFor(err)));
    } finally {
      this.busy = false;
    }
  }

  /** Hide / show again: the row is replaced by the answer (it may leave the current filter on the next load). */
  private async act(call: () => Promise<DirectoryAdminRating>, rating: DirectoryAdminRating): Promise<void> {
    this.busy = true;
    try {
      const updated = await call();
      this.items = (this.items ?? []).map(r => r.id === rating.id ? updated : r);
    } catch (err) {
      alert(this.languageService.msg(this.errorFor(err)));
    } finally {
      this.busy = false;
    }
  }

  openAccount(author: DirectoryAuthor): void {
    this.showUser.emit(author.email || author.id);
  }

  formatDate(iso: string | null | undefined): string {
    if (!iso) return '';
    return new Intl.DateTimeFormat(siteLanguageTag(), { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
  }

  private errorFor(err: unknown): string {
    const status = (err as HttpErrorResponse)?.status;
    if (status === 0 || status === 502 || status === 503 || status === 504) return 'directory_unavailable';
    if (status === 404) return 'admin_directory_not_found';
    console.warn('Directory moderation request failed', err);
    return 'admin_request_error';
  }
}
