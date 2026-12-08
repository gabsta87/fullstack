import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {CommonModule, formatDate} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {closeOutline, eyeOffOutline, eyeOutline, personCircleOutline, refreshOutline, trashOutline} from 'ionicons/icons';
import {DirectoryService} from '../../services/directory.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {DirectoryAdminRating, DirectoryAdminRatingGroup, DirectoryAuthor, DirectoryGroupBy, DirectoryRatingFilter} from '../../models/directory.model';
import {DIRECTORY_HIDE_REASON_MAX, scoreTone} from '../../utils/directory';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';

export type HiddenFilter = 'all' | 'visible' | 'hidden';
/** One row per rating, or one row per author / per number (a row opens its ratings). */
export type DirectoryView = 'ratings' | DirectoryGroupBy;

/**
 * Moderation of the phone directory, one rating per row (newest change first): click an author for all their
 * ratings, a number for all its ratings, with the average score of what the filters match; open the author's
 * profile; hide (with a reason) / show again / delete. Or grouped by author / by number (count, hidden, average,
 * last change): a group opens its ratings.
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

  readonly pageSize = 50;
  readonly hiddenFilters: HiddenFilter[] = ['all', 'visible', 'hidden'];
  readonly views: DirectoryView[] = ['ratings', 'AUTHOR', 'NUMBER'];

  view: DirectoryView = 'ratings';
  groups: DirectoryAdminRatingGroup[] | null = null;
  readonly scoreTone = scoreTone;

  hiddenFilter: HiddenFilter = 'all';
  author: DirectoryAuthor | null = null;
  entryId: number | null = null;
  page = 0;

  items: DirectoryAdminRating[] | null = null;
  total = 0;
  /** Average score of every rating the filters match (all pages); null when there is none. */
  average: number | null = null;
  busy = false;
  errorKey: string | null = null;

  constructor(private directory: DirectoryService, private router: Router, public languageService: LanguageManagerService) {
    addIcons({closeOutline, eyeOffOutline, eyeOutline, personCircleOutline, refreshOutline, trashOutline});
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
    if (this.view !== 'ratings') return this.loadGroups(this.view);
    this.busy = true;
    this.errorKey = null;
    try {
      const result = await this.directory.ratings(this.filter, this.page, this.pageSize);
      this.items = result.items;
      this.total = result.total;
      this.average = result.average ?? null;
    } catch (err) {
      this.items = [];
      this.total = 0;
      this.average = null;
      this.errorKey = this.errorFor(err);
    } finally {
      this.busy = false;
    }
  }

  private async loadGroups(by: DirectoryGroupBy): Promise<void> {
    this.busy = true;
    this.errorKey = null;
    try {
      const result = await this.directory.groups(by, this.filter.hidden, this.page, this.pageSize);
      this.groups = result.items;
      this.total = result.total;
    } catch (err) {
      this.groups = [];
      this.total = 0;
      this.errorKey = this.errorFor(err);
    } finally {
      this.busy = false;
    }
  }

  /** Grouped views start without an author or number filter (a group sets one when opened). */
  setView(view: DirectoryView): void {
    if (view === this.view) return;
    this.view = view;
    this.groups = null;
    this.items = null;
    this.author = null;
    this.entryId = null;
    this.page = 0;
    this.load();
  }

  /** A group opens the list of its ratings (same hidden filter). */
  openGroup(group: DirectoryAdminRatingGroup): void {
    this.view = 'ratings';
    this.groups = null;
    this.author = group.author;
    this.entryId = group.author ? null : group.entryId;
    this.page = 0;
    this.load();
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

  /** The author's profile page (authors are advertisers); back returns to the dashboard. */
  openProfile(author: DirectoryAuthor): void {
    this.router.navigate(['/profile'], { queryParams: { id: author.id }, state: { from: this.router.url } });
  }

  /** Color of a mean score: the tone of the nearest whole score. */
  averageTone(value: number): string {
    return scoreTone(Math.round(value));
  }

  formatAverage(value: number): string {
    return String(Math.round(value * 10) / 10);
  }

  formatDate(iso: string | null | undefined): string {
    if (!iso) return '';
    return formatDate(iso, ADMIN_DATE_TIME, 'en');
  }

  private errorFor(err: unknown): string {
    const status = (err as HttpErrorResponse)?.status;
    if (status === 0 || status === 502 || status === 503 || status === 504) return 'directory_unavailable';
    if (status === 404) return 'admin_directory_not_found';
    console.warn('Directory moderation request failed', err);
    return 'admin_request_error';
  }
}
