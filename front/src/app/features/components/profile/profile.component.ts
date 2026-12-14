import {sortByMastery} from "../../utils/languages";
import {Component, CUSTOM_ELEMENTS_SCHEMA, ElementRef, OnDestroy, OnInit, ViewChild, ChangeDetectionStrategy} from '@angular/core';
import {ActivatedRoute, Router} from '@angular/router';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {
  IonButton,
  IonContent,
  IonIcon,
  IonModal,
  IonSpinner,
  IonTextarea,
  ModalController,
} from '@ionic/angular';
import {AuthModalComponent} from '../auth-modal/auth-modal.component';
import {timeAgo} from '../../utils/time-ago';
import {WorkerAccountService} from '../../services/worker-account.service';
import {addIcons} from 'ionicons';
import {mapsSearchUrl} from '../../utils/maps';
import {presenceSummary, PresenceStay, PresenceSummary, presenceToday, upcomingStays} from '../../utils/presence';
import {PresenceCalendarComponent} from '../presence-calendar/presence-calendar.component';
import {
  mapOutline,
  informationCircleOutline,
  alertCircleOutline,
  arrowUpCircleOutline,
  flag,
  flagOutline,
  bodyOutline,
  calendarOutline,
  callOutline,
  chevronBackOutline,
  chevronForwardOutline,
  closeOutline,
  heart,
  heartOutline,
  locationOutline,
  logoWhatsapp,
  notifications,
  notificationsOutline,
  personOutline,
  playCircleOutline,
  timeOutline,
  warningOutline,
  womanOutline,
  shieldCheckmarkOutline,
  trashOutline,
  banOutline,
  lockClosedOutline,
  lockOpenOutline,
  shieldCheckmark, closeCircleOutline
} from 'ionicons/icons';
import {Comment, PhotoItem, VideoItem} from '../../models/items.model';
import {WorkerPublicFullProfile} from "../../models/user.model";
import {HeaderComponent} from "../header/header.component";
import {ServiceInfoComponent} from "../service-info/service-info.component";
import {ClientAccountService} from "../../services/client-account.service";
import {AuthService} from "../../services/auth.service";
import {Service} from "../../models/common.model";
import {LanguageManagerService} from "../../services/language-manager.service";
import {formatPhone, whatsappNumber} from "../../utils/phone";
import {firstValueFrom, Subscription} from "rxjs";
import {AdminService} from "../../services/admin-service";
import {WorkerService} from "../../services/worker.service";
import {canManageAccount} from "../../utils/admin-rights";
import {UserRole} from "../../models/roles";

@Component({
    selector: 'app-profile',
    templateUrl: './profile.component.html',
    styleUrls: ['./profile.component.scss'],
    imports: [
        CommonModule, FormsModule, IonContent, IonButton, IonIcon, HeaderComponent, IonModal, IonTextarea, IonSpinner, ServiceInfoComponent, PresenceCalendarComponent,
    ],
    changeDetection: ChangeDetectionStrategy.Eager,
    schemas: [CUSTOM_ELEMENTS_SCHEMA]
})
export class ProfileComponent implements OnInit, OnDestroy {
  protected readonly sortByMastery = sortByMastery;

  @ViewChild('swiperRef') swiperRef?: ElementRef;

  services! : Service[];

  workerServices: Service[] = [];

  modalMedia: { type: 'photo' | 'video'; url: string; thumbnailUrl?: string | null }[] = [];

  worker: WorkerPublicFullProfile | null = null;
  isFavorite     = false;
  notifyEnabled  = false;
  isClient       = false;
  /** Not logged in: the favorite button leads to the login, with a word on why. */
  isAnonymous    = false;
  /** The advertiser looking at their own profile: they can flag its comments. */
  isOwner        = false;
  isImageOpen    = false;
  isContactOpen  = false;

  private clientAccountSub?: Subscription;
  private adminSub?: Subscription;
  /** Admin visiting: moderation from the profile itself (ban, lock, delete comments), refreshed live. */
  isAdmin = false;
  adminBusy = false;
  adminError: string | null = null;

  newCommentText: string = '';
  isSubmittingReview: boolean = false;

  constructor(private route: ActivatedRoute,
              private clientAccountService: ClientAccountService,
              protected authService : AuthService,
              private router: Router,
              protected languageService : LanguageManagerService,
              private adminService: AdminService,
              private workerService: WorkerService,
              private modalCtrl: ModalController,
              private workerAccountService: WorkerAccountService
  ) {
    addIcons({
      callOutline, logoWhatsapp, heartOutline, heart, mapOutline, informationCircleOutline,
      notificationsOutline, notifications, warningOutline,
      chevronBackOutline, chevronForwardOutline, closeOutline,
      playCircleOutline, locationOutline, calendarOutline,
      bodyOutline, timeOutline, womanOutline, personOutline,
      alertCircleOutline, arrowUpCircleOutline, flag, flagOutline, shieldCheckmarkOutline, shieldCheckmark, trashOutline, banOutline, lockClosedOutline, lockOpenOutline, closeCircleOutline
    });
  }

  ngOnInit(): void {
    this.worker = this.route.snapshot.data['profile'] ?? null;
    this.services = this.route.snapshot.data['services'] ?? [];

    if (this.worker && this.worker.servicesId) {
      this.workerServices = this.services.filter(s =>
        this.worker!.servicesId.includes(s.id)
      );
    }

    const currentUser = this.authService.getUser();
    this.isClient = currentUser?.role === 'CLIENT';
    this.isAnonymous = !currentUser;
    this.isOwner = !!this.worker && currentUser?.role === UserRole.WORKER && currentUser.id === this.worker.id;

    if (this.worker && this.worker.comments) {
      this.sortAndPrepareComments(currentUser?.id);
    }

    const role = currentUser?.role;
    this.isAdmin = !!this.worker && (role === UserRole.ADMIN || role === UserRole.SUPER_ADMIN)
      && canManageAccount(currentUser, { id: this.worker.id, role: UserRole.WORKER });
    if (this.isAdmin) {
      this.adminSub = this.adminService.workerChanged$.subscribe(id => {
        if (id === this.worker?.id) void this.reloadProfile();
      });
    }

    this.listenAsClient();
  }

  /** Favorite and "notify me" states of a logged-in visitor, live from the local cache. */
  private listenAsClient(): void {
    if (this.isClient && this.worker) {
      this.clientAccountService.ensureLoaded();
      this.clientAccountSub = this.clientAccountService.listenToMyAccount().subscribe({
        next: (clientAccount) => {
          // Favorite state, live from the local cache
          this.isFavorite = clientAccount?.favorites?.some(f => f.id === this.worker?.id) ?? false;
        },
        error: (err) => console.error('Client favorites stream error', err)
      });
      if (!this.worker.available) {
        this.clientAccountService.getAvailabilityAlerts()
          .then(ids => this.notifyEnabled = ids.includes(this.worker!.id))
          .catch(err => console.warn('Could not load the availability alerts', err));
      }
    }
  }

  /**
   * Anonymous visitor: favorites need a visitor account. The login opens with a word on why; once logged in
   * as a visitor, the profile is added to the favorites and the page stays here.
   */
  async favoriteAsAnonymous(): Promise<void> {
    const modal = await this.modalCtrl.create({
      component: AuthModalComponent,
      componentProps: { mode: 'login', notice: this.languageService.msg('favorites_need_account'), stayOnPage: true }
    });
    await modal.present();
    const { data: loggedIn } = await modal.onWillDismiss();
    if (!loggedIn) return;
    const user = this.authService.getUser();
    this.isAnonymous = !user;
    this.isClient = user?.role === 'CLIENT';
    if (!this.isClient || !this.worker) return;
    this.listenAsClient();
    try {
      await this.clientAccountService.addFavorite(this.worker.id);
    } catch (error) {
      console.error('Could not add the favorite', error);
    }
  }

  /** Flags a comment of one's own profile (optional reason); it disappears for visitors until an admin decides. */
  async flagComment(comment: Comment): Promise<void> {
    const reason = prompt(this.languageService.msg('comment_flag_prompt'));
    if (reason === null) return;
    try {
      const saved = await this.workerAccountService.flagComment(comment.id, reason);
      comment.flagged = saved.flagged;
    } catch (err) {
      console.error('Could not flag the comment', err);
      alert(this.languageService.msg((err as { status?: number })?.status === 409 ? 'comment_flag_kept' : 'generic_error'));
    }
  }

  /** "3 hours ago" (site language), empty when never refreshed. */
  refreshedAgo(): string {
    return timeAgo(this.worker?.lastRefreshed, this.languageService.currentCode);
  }

  // ── Gallery navigation ──────────────────────────────────────────────────────────────

  /** Avatar click: opens the gallery on the first photo, if any. */
  openFirstPhoto(): void {
    const first = this.worker?.photos?.[0];
    if (first) this.openMedia(first);
  }

  openMedia(clickedItem: PhotoItem | VideoItem) {
    if (!this.worker) return;

    const photoItems = (this.worker.photos || []).map(p => ({
      type: 'photo' as const,
      url: p.originalUrl
    }));

    const videoItems = (this.worker.videos || []).map(v => ({
      type: 'video' as const,
      url: v.url,
      thumbnailUrl: v.thumbnailUrl
    }));

    // Photos and videos in one list
    this.modalMedia = [...photoItems, ...videoItems];

    // Index of the clicked item in that list
    const targetUrl = 'originalUrl' in clickedItem ? clickedItem.originalUrl : clickedItem.url;
    const globalIndex = this.modalMedia.findIndex(m => m.url === targetUrl);

    this.isImageOpen = true;

    setTimeout(() => {
      const swiperEl = this.swiperRef?.nativeElement;
      if (swiperEl && swiperEl.swiper) {
        swiperEl.swiper.update();
        swiperEl.swiper.slideToLoop(globalIndex >= 0 ? globalIndex : 0, 0);

        swiperEl.addEventListener('swiperslidechange', () => {
          this.onSlideChange();
        });
      }
    }, 100);
  }

  closeFullSizeImage() {
    this.isImageOpen = false;
  }

  slideNext() {
    if (this.swiperRef && this.swiperRef.nativeElement.swiper) {
      this.swiperRef.nativeElement.swiper.slideNext(300);
    }
  }

  slidePrev() {
    if (this.swiperRef && this.swiperRef.nativeElement.swiper) {
      this.swiperRef.nativeElement.swiper.slidePrev(300);
    }
  }

  // Called by Swiper on every slide change
  onSlideChange() {
    const swiperEl = this.swiperRef?.nativeElement;
    if (swiperEl && swiperEl.shadowRoot) {
      // All video elements inside Swiper's shadow DOM
      const videos = swiperEl.shadowRoot.querySelectorAll('video');
      videos.forEach((video: HTMLVideoElement) => {
        video.pause();
        // Optional: rewind the video so it restarts from the beginning
        // video.currentTime = 0;
      });
    }
  }

  // ── User actions ──────────────────────────────────────────────────────────

  openContactModal() {
    this.isContactOpen = true;
  }

  closeContactModal() {
    this.isContactOpen = false;
  }

  async toggleFavorite(): Promise<void> {
    if (!this.worker || !this.isClient) return;

    try {
      if (this.isFavorite) {
        await this.clientAccountService.removeFavorite(this.worker.id);
      } else {
        await this.clientAccountService.addFavorite(this.worker.id);
      }
    } catch (error) {
      console.error('Could not toggle the favorite', error);
    }
  }

  /** "Notify me when back": one email when this unavailable profile is available again. */
  async toggleNotify(): Promise<void> {
    if (!this.isClient || !this.worker) return;
    const enable = !this.notifyEnabled;
    try {
      await this.clientAccountService.setAvailabilityAlert(this.worker.id, enable);
      this.notifyEnabled = enable;
      if (enable) alert(this.languageService.msg('notify_enabled'));
    } catch (err) {
      console.error('Could not change the availability alert', err);
      alert(this.languageService.msg('notify_error'));
    }
  }

  async report(): Promise<void> {
    const reason = prompt(this.languageService.msg('report_reason_prompt'));
    if (reason === null || !this.worker?.id) return; // cancelled

    if (!reason.trim()) {
      alert(this.languageService.msg('report_reason_required'));
      return;
    }
    try {
      await this.clientAccountService.reportAccount(reason.trim(), this.worker.id);
      alert(this.languageService.msg('report_sent'));
    } catch (err) {
      console.error('Could not send the report', err);
      alert(this.languageService.msg('report_error'));
    }
  }

  goBack(): void {
    const state = window.history.state;
    if (state && state.from) {
      this.router.navigateByUrl(state.from); // Back to the favorites
    } else {
      this.router.navigateByUrl('/'); // Fall back to the gallery on direct access
    }
  }

  // ── Reviews ───────────────────────────────────────────────────────────────

  async submitReview(): Promise<void> {
    if (!this.worker || !this.newCommentText.trim() || !this.isClient) return;

    this.isSubmittingReview = true;
    try {
      const savedComment: Comment = await this.clientAccountService.postComment(this.worker.id, this.newCommentText);

      if (!this.worker.comments) {
        this.worker.comments = [];
      }

      const currentUser = this.authService.getUser();
      const existingIndex = this.worker.comments.findIndex(c => c.authorId === currentUser?.id);

      if (existingIndex >= 0) {
        // Editing an existing comment
        this.worker.comments[existingIndex] = savedComment;
      } else {
        // New comment
        this.worker.comments.unshift(savedComment);
      }

      // Sort again and keep the comment at the top
      this.sortAndPrepareComments(currentUser?.id);

    } catch (err) {
      console.error('Could not post the review', err);
      alert(this.languageService.msg('comment_save_error'));
    } finally {
      this.isSubmittingReview = false;
    }
  }

  /**
   * Sorts the comments:
   * 1. The logged-in client's comment first.
   * 2. The others from newest to oldest.
   * 3. PRE-FILLS the text field when the client has already written a comment.
   */
  private sortAndPrepareComments(currentUserId?: string): void {
    if (!this.worker || !this.worker.comments) return;

    // Newest first
    this.worker.comments.sort((a, b) => new Date(b.date).getTime() - new Date(a.date).getTime());

    if (currentUserId) {
      const myComment = this.worker.comments.find(c => c.authorId === currentUserId);
      if (myComment) {
        // Pre-fill the edit field with the existing review
        this.newCommentText = myComment.content;

        // Take the client's own comment out of the list and put it first
        this.worker.comments = [
          myComment,
          ...this.worker.comments.filter(c => c.authorId !== currentUserId)
        ];
      }
    }
  }

  hasMyComment(): boolean { return this.worker?.comments?.some(c => c.authorId === this.authService.getUser()?.id) ?? false; }
  myCommentRefused(): boolean {
    return this.worker?.comments?.some(c => c.rejected && c.authorId === this.authService.getUser()?.id) ?? false;
  }

  // ── Admin moderation ───────────────────────────────────────────────────────

  private async reloadProfile() {
    if (!this.worker) return;
    try {
      this.worker = await firstValueFrom(this.workerService.refreshProfile(this.worker.id));
      this.workerServices = this.services.filter(s => this.worker!.servicesId?.includes(s.id));
      this.sortAndPrepareComments(this.authService.getUser()?.id);
    } catch (err) {
      console.error('Could not reload the profile', err);
    }
  }

  /** Ban / lock (or lift them). Same endpoint and rules as the dashboard; the backend checks the rights. */
  async adminSetStatus(change: { banned?: boolean; locked?: boolean }) {
    if (!this.worker || this.adminBusy) return;
    if (change.banned && !confirm(this.languageService.msg('admin_ban_confirm', { name: this.worker.username }))) return;
    this.adminBusy = true;
    this.adminError = null;
    try {
      await firstValueFrom(this.adminService.updateWorkerStatus(this.worker.id, change));
      await this.reloadProfile();
    } catch (err) {
      console.error('Status change failed', err);
      this.adminError = this.languageService.msg('admin_action_error');
    } finally {
      this.adminBusy = false;
    }
  }

  /** Withdraws a certified age (a mistake, a forged document found later): the advertiser may send a new request. */
  async adminRevokeAge() {
    if (!this.worker || this.adminBusy) return;
    const reason = prompt(this.languageService.msg('age_cert_revoke_reason', { name: this.worker.username }))?.trim();
    if (!reason) return;
    this.adminBusy = true;
    this.adminError = null;
    try {
      await this.adminService.revokeAgeCertification(this.worker.id, reason);
      await this.reloadProfile();
    } catch (err) {
      console.error('Age certification revocation failed', err);
      this.adminError = this.languageService.msg('admin_action_error');
    } finally {
      this.adminBusy = false;
    }
  }

  async adminDeleteComment(comment: Comment) {
    if (!confirm(this.languageService.msg('admin_comment_delete_confirm', { author: comment.authorUsername || '' }))) return;
    this.adminError = null;
    try {
      await this.adminService.deleteComment(comment.id);
      await this.reloadProfile();
    } catch (err) {
      console.error('Comment deletion failed', err);
      this.adminError = this.languageService.msg('admin_action_error');
    }
  }

  ngOnDestroy(): void {
    this.adminSub?.unsubscribe();
    this.clientAccountSub?.unsubscribe();
    document.body.style.overflow = '';
  }

  protected readonly formatPhone = formatPhone;
  protected readonly whatsappNumber = whatsappNumber;

  /** Presence calendar summary, or null when the advertiser set no days to come (then nothing is shown). */
  presence(worker: WorkerPublicFullProfile): PresenceSummary | null {
    const today = presenceToday();
    return upcomingStays(worker.presence, today).length ? presenceSummary(worker.presence, today) : null;
  }

  /**
   * The presence calendar in a few words, for the header: "In Geneva until 17 Dec · then Lausanne 4–8 Jan".
   * Null when the advertiser set no days to come.
   */
  presenceShort(worker: WorkerPublicFullProfile): string | null {
    const p = this.presence(worker);
    if (!p) return null;
    const parts: string[] = [];
    if (p.current) {
      const city = p.current.stay.zoneName ?? '';
      parts.push(p.current.daysLeft === 1
        ? this.languageService.msg('presence_short_last_day', {city})
        : this.languageService.msg('presence_short_until', {city, end: this.formatDay(p.current.stay.end, true)}));
    }
    if (p.next) {
      const params = {city: p.next.zoneName ?? '', dates: this.formatStay(p.next, true)};
      parts.push(this.languageService.msg(p.current ? 'presence_short_then' : 'presence_short_next', params));
    }
    return parts.join(' · ');
  }

  scrollToPresence(): void {
    document.getElementById('presence')?.scrollIntoView({behavior: 'smooth', block: 'start'});
  }

  private dateLocale(): string {
    const code = (this.languageService.currentCode || 'fr').toLowerCase();
    return code === 'ua' ? 'uk' : code;
  }

  /** "19 December" (short: "19 Dec") in the site's language. */
  formatDay(day: string, short = false): string {
    return new Intl.DateTimeFormat(this.dateLocale(), {day: 'numeric', month: short ? 'short' : 'long', timeZone: 'UTC'})
      .format(new Date(day + 'T00:00:00Z'));
  }

  /** "3 – 8 January" (one day: "3 January"; short: "3–8 Jan"). */
  formatStay(stay: PresenceStay, short = false): string {
    if (stay.start === stay.end) return this.formatDay(stay.start, short);
    return new Intl.DateTimeFormat(this.dateLocale(), {day: 'numeric', month: short ? 'short' : 'long', timeZone: 'UTC'})
      .formatRange(new Date(stay.start + 'T00:00:00Z'), new Date(stay.end + 'T00:00:00Z'));
  }

  /** Google Maps search of the address the advertiser chose (opened in a new tab). */
  mapsUrl(worker: WorkerPublicFullProfile): string {
    return mapsSearchUrl(worker.address, worker.geographicZone?.name) ?? '';
  }
}
