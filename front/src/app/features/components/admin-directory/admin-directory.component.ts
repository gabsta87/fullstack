import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {Router} from '@angular/router';
import {CommonModule, formatDate} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {arrowDownOutline, arrowUpOutline, chevronDownOutline, chevronForwardOutline, closeOutline, eyeOffOutline, eyeOutline, personCircleOutline, searchOutline, trashOutline} from 'ionicons/icons';
import {DirectoryService} from '../../services/directory.service';
import {formatPhone} from '../../utils/phone';
import {LanguageManagerService} from '../../services/language-manager.service';
import {DirectoryAdminRating, DirectoryAdminRatingGroup, DirectoryAuthor, DirectoryGroupBy, DirectoryGroupSort, DirectoryRatingFilter} from '../../models/directory.model';
import {DIRECTORY_HIDE_REASON_MAX, scoreTone} from '../../utils/directory';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';

export type HiddenFilter = 'all' | 'visible' | 'hidden';
/** One row per rating, or one row per author / per number (a row opens its ratings). */
export type DirectoryView = 'ratings' | DirectoryGroupBy;

/**
 * Moderation of the phone directory, one rating per row (newest change first): click an author for all their
 * ratings, a number for all its ratings, with the average score of what the filters match; open the author's
 * profile; hide (with a reason) / show again / delete. Or grouped by author / by number (count, hidden, average,
 * last change): a group opens its ratings under its row (the grouped list stays), or as the filtered list.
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
  /** Search: "#12" (a number), or part of an advertiser's pseudo or e-mail; applies in every view. */
  query = '';
  private queryTimer: ReturnType<typeof setTimeout> | undefined;
  /** Grouped views: sorted by the directory (the list is paged), most recent change first by default. */
  readonly groupSorts: DirectoryGroupSort[] = ['RATINGS', 'HIDDEN', 'AVERAGE', 'LAST'];
  groupSort: DirectoryGroupSort = 'LAST';
  groupDescending = true;
  /** How many ratings the search and the author / number filters match: all, visible, hidden (null: unknown). */
  counts: Record<HiddenFilter, number> | null = null;
  author: DirectoryAuthor | null = null;
  entryId: number | null = null;
  /** The number filtered on (shown in the filter chip), E.164. */
  entryPhone: string | null = null;
  page = 0;

  items: DirectoryAdminRating[] | null = null;
  total = 0;
  /** Average score of every rating the filters match (all pages); null when there is none. */
  average: number | null = null;
  busy = false;
  errorKey: string | null = null;

  /** Groups opened in place, by key: their first ratings (null while loading). */
  private opened = new Map<string, DirectoryAdminRating[] | null>();

  constructor(private directory: DirectoryService, private router: Router, public languageService: LanguageManagerService) {
    addIcons({arrowDownOutline, arrowUpOutline, chevronDownOutline, chevronForwardOutline, closeOutline, eyeOffOutline, eyeOutline, personCircleOutline, searchOutline, trashOutline});
  }

  ngOnInit(): void {
    this.load();
  }

  get filter(): DirectoryRatingFilter {
    return {
      workerId: this.author?.id,
      entryId: this.entryId ?? undefined,
      hidden: this.hiddenFilter === 'all' ? undefined : this.hiddenFilter === 'hidden',
      q: this.query.trim() || undefined,
    };
  }

  get pageCount(): number {
    return Math.max(1, Math.ceil(this.total / this.pageSize));
  }

  /** keepOpen: after a deletion, the opened groups stay open (without the deleted rating). */
  async load(keepOpen = false): Promise<void> {
    if (!keepOpen) this.opened.clear();
    this.loadCounts();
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
      const result = await this.directory.groups(by, this.filter, this.groupSort, this.groupDescending, this.page, this.pageSize);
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

  /** Counts shown in the visible / hidden filter: two one-row pages of the same search (the directory counts). */
  private async loadCounts(): Promise<void> {
    const base = { ...this.filter, hidden: undefined };
    try {
      const [visible, hidden] = await Promise.all([
        this.directory.ratings({ ...base, hidden: false }, 0, 1),
        this.directory.ratings({ ...base, hidden: true }, 0, 1),
      ]);
      this.counts = { all: visible.total + hidden.total, visible: visible.total, hidden: hidden.total };
    } catch {
      this.counts = null; // the list shows the error
    }
  }

  /** Searched a moment after the last key. */
  onQuery(value: string): void {
    this.query = value;
    clearTimeout(this.queryTimer);
    this.queryTimer = setTimeout(() => {
      this.page = 0;
      this.load();
    }, 300);
  }

  /** A column header of the grouped list: sorts on it, highest first; again: the other way. */
  sortGroups(column: DirectoryGroupSort): void {
    this.groupDescending = this.groupSort === column ? !this.groupDescending : true;
    this.groupSort = column;
    this.page = 0;
    this.load();
  }

  ariaSort(column: DirectoryGroupSort): string | null {
    return this.groupSort === column ? (this.groupDescending ? 'descending' : 'ascending') : null;
  }

  /** Grouped views start without an author or number filter (a group sets one when opened). */
  setView(view: DirectoryView): void {
    if (view === this.view) return;
    this.view = view;
    this.groups = null;
    this.items = null;
    this.author = null;
    this.entryId = null;
    this.entryPhone = null;
    this.page = 0;
    this.load();
  }

  private groupKey(group: DirectoryAdminRatingGroup): string {
    return this.view === 'NUMBER' ? `n${group.entryId}` : `a${group.author?.id ?? ''}`;
  }

  isOpen(group: DirectoryAdminRatingGroup): boolean {
    return this.opened.has(this.groupKey(group));
  }

  openedRatings(group: DirectoryAdminRatingGroup): DirectoryAdminRating[] | null {
    return this.opened.get(this.groupKey(group)) ?? null;
  }

  /** Opens (or closes) a group's ratings under its row, with the same hidden filter; the grouped list stays. */
  async toggleGroup(group: DirectoryAdminRatingGroup): Promise<void> {
    const key = this.groupKey(group);
    if (this.opened.has(key)) {
      this.opened.delete(key);
      return;
    }
    this.opened.set(key, null);
    const filter: DirectoryRatingFilter = this.view === 'NUMBER'
        ? { ...this.filter, entryId: group.entryId ?? undefined }
        : { ...this.filter, workerId: group.author?.id };
    try {
      const result = await this.directory.ratings(filter, 0, this.pageSize);
      if (this.opened.has(key)) this.opened.set(key, result.items);
    } catch (err) {
      this.opened.delete(key);
      alert(this.languageService.msg(this.errorFor(err)));
    }
  }

  /** The flat list of a group's ratings (all its pages). */
  openGroup(group: DirectoryAdminRatingGroup): void {
    this.view = 'ratings';
    this.groups = null;
    this.author = group.author;
    this.entryId = group.author ? null : group.entryId;
    this.entryPhone = group.author ? null : group.phone;
    this.page = 0;
    this.load();
  }

  setHidden(filter: HiddenFilter): void {
    this.hiddenFilter = filter;
    this.page = 0;
    this.load();
  }

  /** An author's ratings, as the flat list (from a grouped view too). */
  byAuthor(author: DirectoryAuthor): void {
    this.leaveGroups();
    this.author = author;
    this.page = 0;
    this.load();
  }

  byNumber(entryId: number, phone: string): void {
    this.leaveGroups();
    this.entryId = entryId;
    this.entryPhone = phone;
    this.page = 0;
    this.load();
  }

  private leaveGroups(): void {
    if (this.view === 'ratings') return;
    this.view = 'ratings';
    this.groups = null;
    this.author = null;
    this.entryId = null;
    this.entryPhone = null;
  }

  clearAuthor(): void {
    this.author = null;
    this.page = 0;
    this.load();
  }

  clearNumber(): void {
    this.entryId = null;
    this.entryPhone = null;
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
      for (const [key, list] of this.opened) {
        if (list) this.opened.set(key, list.filter(r => r.id !== rating.id));
      }
      await this.load(true);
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
      for (const [key, list] of this.opened) {
        if (list) this.opened.set(key, list.map(r => r.id === rating.id ? updated : r));
      }
      this.loadCounts();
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

  formatPhone(phone: string | null | undefined): string {
    return formatPhone(phone);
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
