import {SupportComponent} from '../support/support.component';
import {SupportService} from '../../services/support.service';
import {Component, OnInit, OnDestroy, ChangeDetectionStrategy, HostListener, inject} from '@angular/core';
import {inactivityState, refreshDelay} from '../../utils/refresh-delay';
import {localeOf} from '../../utils/time-ago';
import {CdkDrag, CdkDragDrop, CdkDragPlaceholder, CdkDropList, moveItemInArray} from '@angular/cdk/drag-drop';
import {CommonModule} from "@angular/common";
import {
  IonAvatar,
  IonBadge,
  IonButton,
  IonCard,
  IonCardContent,
  IonCheckbox,
  IonChip,
  IonCol,
  IonContent,
  IonFabButton,
  IonGrid,
  IonIcon,
  IonInput,
  IonItem,
  IonLabel,
  IonProgressBar,
  IonRow,
  IonSegment,
  IonSegmentButton,
  IonSelect,
  IonSelectOption,
  IonSpinner,
  IonTextarea,
  IonToolbar,
} from '@ionic/angular';
import {FormsModule} from "@angular/forms";
import {HeaderComponent} from "../header/header.component";
import {filter, firstValueFrom, map, Observable} from "rxjs";
import {BODY_TYPES_LIST, EYES_COLOR_LIST, HAIR_COLOR_LIST, PhotoItem, VideoItem} from "../../models/items.model";
import {ActivatedRoute, Router} from "@angular/router";
import {AgeDisplay, WorkerPrivateProfile, WorkerProfileUpdate} from "../../models/user.model";
import {RefreshStatus, StorageUsage, WorkerAccountService} from "../../services/worker-account.service";
import {tap} from "rxjs/operators";
import {addIcons} from "ionicons";
import {
  addCircleOutline, camera, cloudUploadOutline, move, star, starOutline, trashOutline,timeOutline, cameraOutline,
  warningOutline, shieldCheckmarkOutline, shieldOutline, chevronDownCircleOutline, closeCircleOutline, eyeOffOutline,
  eyeOutline, mailOutline, closeCircle, addOutline, alertCircleOutline, personCircleOutline, downloadOutline,
  arrowUpCircleOutline, documentTextOutline, moonOutline, shieldCheckmark, idCardOutline, informationCircleOutline} from 'ionicons/icons';
import {AccountSettingsComponent} from "../account-settings/account-settings.component";
import {DirectoryComponent} from "../directory/directory.component";
import {GeographicZone} from "../../models/filter.model";
import {ZoneSelectorComponent} from "../zone-selector/zone-selector.component";
import {ServiceInfoComponent} from "../service-info/service-info.component";
import {CertificationStatus, Service} from "../../models/common.model";
import {ModalController} from "@ionic/angular";
import {CertificationModalComponent} from "../certification-modal/certification-modal.component";
import {RefreshModalComponent} from "../refresh-modal/refresh-modal.component";
import {LanguageManagerService} from "../../services/language-manager.service";
import {AccountService} from "../../services/account-service";
import {WorkerTermsService} from "../../services/worker-terms.service";
import {sanitizePhone, sanitizePhoneTyping} from "../../utils/input-limits";
import {formatPhone, parsePhone, phoneReading} from "../../utils/phone";
import {HttpErrorResponse} from "@angular/common/http";
import {birthdateBounds, birthdateError} from "../../utils/birthdate";
import {settingsErrorKey} from "../../utils/error-messages";
import {certificationState} from "../../utils/certification-state";
import {AgeCertificationModalComponent} from "../age-certification-modal/age-certification-modal.component";
import {sortByMastery} from "../../utils/languages";
import {siteLanguageTag} from "../../interceptors/jwt.interceptor";
import {formatFileSize} from "../../utils/file-size";
import {ALLOWED_UPLOAD_TYPES, isFileDrag, isOverlayOpen, splitUploadable} from "../../utils/file-drag";

import {InputLimits} from '../../utils/input-limits';
import {PresenceStay} from '../../utils/presence';
import {PresenceCalendarComponent} from '../presence-calendar/presence-calendar.component';
@Component({
    selector: 'app-profile-management',
    imports: [CommonModule, FormsModule, IonAvatar, IonBadge, IonButton, IonCard, IonCardContent, IonCheckbox, IonChip, IonCol, IonContent, IonFabButton, IonGrid, IonIcon, IonInput, IonItem, IonLabel, IonProgressBar, IonRow, IonSegment, IonSegmentButton, IonSelect, IonSelectOption, IonSpinner, IonTextarea, IonToolbar, HeaderComponent, AccountSettingsComponent, ZoneSelectorComponent, ServiceInfoComponent, DirectoryComponent, SupportComponent, PresenceCalendarComponent,
      CdkDropList, CdkDrag, CdkDragPlaceholder],
    templateUrl: './profile-management.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./profile-management.component.scss']
})
export class ProfileManagementComponent implements OnInit, OnDestroy {
  /** Longest description the server accepts. */
  readonly descriptionMax = InputLimits.DESCRIPTION_MAX;


  activeTab     : 'profile' | 'photos' | 'calendar' | 'settings' | 'directory' | 'messages' | 'subscription' = 'profile';
  /** Unread replies of the admins (badge on the Messages tab). */
  readonly unreadSupport$ = inject(SupportService).unreadCount$;

  currentUser$! : Observable<WorkerPrivateProfile>;
  allServices!  : Service[];
  photos: (PhotoItem & { isMain: boolean })[] = [];
  videos$!: Observable<VideoItem[]>;
  allLocations! : GeographicZone[];
  childZoneId: number | undefined = undefined;
  parentZoneId: number | undefined = undefined;

  // Profile form
  lastServerState: WorkerProfileUpdate = {};

  /** Date picker limited to adults; typing any date stays possible (checked when the field is left). */
  readonly birthdateBounds = birthdateBounds();
  birthdateErrorKey: string | null = null;
  profileForm: WorkerProfileUpdate = {};

  /** Files are being dragged over the page: the drop zone turns green and takes them wherever they are dropped. */
  isFileDragOnPage = false;
  private fileDragDepth = 0;
  uploadMessage: string | null = null;
  readonly allowedUploadTypes = ALLOWED_UPLOAD_TYPES.join(', ');

  profileLanguages: { language: string; level: number }[] = [];
  newLangCode: string | null = null;
  newLangLevel: number | null = null;

  constructor(protected workerAccountService: WorkerAccountService,
              private accountService : AccountService,
              private route : ActivatedRoute,
              private router: Router,
              private modalController: ModalController,
              protected languageService: LanguageManagerService,
              protected workerTerms: WorkerTermsService) {
    addIcons({
      addCircleOutline, trashOutline, move, camera, warningOutline, star, starOutline, cloudUploadOutline,
      shieldCheckmarkOutline, shieldOutline, chevronDownCircleOutline, closeCircleOutline, timeOutline,cameraOutline,
      eyeOutline, eyeOffOutline, mailOutline, closeCircle, addOutline, alertCircleOutline, personCircleOutline, downloadOutline,
      arrowUpCircleOutline, documentTextOutline, moonOutline, shieldCheckmark, idCardOutline, informationCircleOutline
    });
  }

  /** The open tab stays in the address (?tab=), without a new history entry: the header's Messages link always works. */
  /** Saves the presence calendar after each gesture; on error, the account (and so the calendar) is reloaded. */
  async savePresence(stays: PresenceStay[]): Promise<void> {
    this.presenceBusy = true;
    this.presenceError = false;
    try {
      await this.workerAccountService.savePresence(stays);
    } catch {
      this.presenceError = true;
      await this.workerAccountService.refreshAccount().catch(() => undefined);
    } finally {
      this.presenceBusy = false;
    }
  }

  keepTabInUrl(tab: string): void {
    this.router.navigate([], {queryParams: {tab}, queryParamsHandling: 'merge', replaceUrl: true});
  }

  async ngOnInit(): Promise<void> {
    // /profile-management?tab=messages (the header's Messages link) opens that tab, also when the page is already open
    this.route.queryParamMap.subscribe(params => {
      if (params.get('tab') === 'messages') this.activeTab = 'messages';
    });
    // 1. Static data
    this.route.data.subscribe((data) => {
      this.allServices = data['services'] || [];
      this.allLocations = data['locations'] || [];
    });

    await firstValueFrom(this.workerAccountService.getCurrentAccount());
    void this.workerAccountService.refreshStorage();
    void this.loadRefreshStatus();

    // 2. Single stream for the UI, keeps the form in sync
    this.currentUser$ = this.workerAccountService.listenToMyAccount().pipe(
      filter((user): user is WorkerPrivateProfile => user !== null),
      tap(user => {
        // Zones and form
        this.childZoneId = user.geographicZone?.id;

        this.photos = (user.photos || [])
          .sort((a, b) => (a.sortOrder ?? 0) - (b.sortOrder ?? 0))
          .map(photo => {
          const isCurrentMain = photo.mainThumbUrl === user.mainThumbUrl;
          return {
            ...photo,
            isMain: isCurrentMain,
            mainThumbUrl: photo.mainThumbUrl // Relative /media URL: served by nginx (proxy.conf.json in dev)
          };
        });

        if (user && user.spokenLanguages) {
          this.profileLanguages = sortByMastery(user.spokenLanguages);
        }

        if (this.childZoneId) {
          const parentZone = this.allLocations.find(parent =>
            parent.subZones?.some(sub => sub.id === this.childZoneId)
          );
          this.parentZoneId = parentZone ? parentZone.id : this.childZoneId;
        } else {
          this.parentZoneId = undefined;
        }

        let cleanBirthdate = '';
        if (user.birthdate) {
          const d = new Date(user.birthdate);
          if (!isNaN(d.getTime())) {
            cleanBirthdate = d.toISOString().split('T')[0];
          }
        }

        this.lastServerState = {
          username : user.username,
          bodyType: user.bodyType,
          eyeColor : user.eyeColor,
          hairColor : user.hairColor,
          geographicZoneId: user.geographicZone?.id,
          description: user.description,
          shortDescription : user.shortDescription,
          address: user.address ?? '',
          phone: user.phone,
          birthdate: cleanBirthdate,
          ageDisplay: user.ageDisplay ?? 'REAL',
          chosenAge: user.chosenAge ?? null
        };

        // The phone is stored without spaces but shown grouped ("+41 79 123 45 67"); a number waiting for its SMS
        // code is shown instead of the current one (the field is read-only meanwhile)
        this.profileForm = { ...this.lastServerState, phone: formatPhone(user.pendingPhone ?? user.phone) };
      })
    );

    // 4. Videos derived from currentUser$
    this.videos$ = this.currentUser$.pipe(
      map(user => user.videos || [])
    );
  }

  isFieldMissing(field: string, me: any): boolean {
    if (!me) return true;
    switch (field) {
      case 'username': return !me.username || me.username.trim() === '';
      case 'email':
        const emailStr = typeof me.email === 'object' ? me.email?.value : me.email;
        return !emailStr || emailStr.trim() === '';
      case 'description': return !me.description || me.description.trim() === '';
      case 'geographicZoneId': return !me.geographicZone || !me.geographicZone.id || me.geographicZone.id == -1;
      case 'phone': return !me.phone || me.phone.trim() === '';
      case 'services': return !me.servicesId || me.servicesId.length === 0;
      case 'photos': return !me.photos || me.photos.length === 0;
      case 'birthday': return !me.birthdate;
      default: return false;
    }
  }

  getMissingFieldsList(me: any): string[] {
    const missing: string[] = [];
    if (!me) return missing;

    const checks: [string, string][] = [
      ['username', 'missing_username'], ['email', 'missing_email'], ['description', 'missing_description'],
      ['geographicZoneId', 'missing_location'], ['phone', 'missing_phone'], ['birthday', 'missing_birthdate'],
      ['services', 'missing_service'], ['photos', 'missing_photo'],
    ];
    for (const [field, key] of checks) {
      if (this.isFieldMissing(field, me)) missing.push(this.languageService.msg(key));
    }
    // During the delay given by a new version the profile is still public: a separate notice, not a missing item
    if (this.workerTerms.pending && !this.workerTerms.deadline) missing.push(this.languageService.msg('missing_terms'));
    // Required to publish: a number confirmed by SMS (the "missing phone" item covers an empty number)
    if (me.phone && !me.phoneVerified) missing.push(this.languageService.msg('issue_phone_not_verified'));
    // Required to publish: the button is in the row of badges under the name (red until sent)
    if (!me.ageCertified) {
      missing.push(this.languageService.msg(me.ageVerification?.status === 'PENDING_APPROVAL' ? 'age_cert_btn_pending' : 'issue_age_not_certified'));
    }

    return missing;
  }

  // ── Certification ────────────────────────────────────────────────────────

  /**
   * Color and label of the certification button. The end and renewal dates come from the server
   * (fixed at approval from the admin settings), see certificationState.
   */
  getCertificationBadge(me: WorkerPrivateProfile, t: any): {
    color: string;
    label: string;
    buttonText: string;
    icon: string;
    isCert: boolean;
    hasNotification: boolean;
    isDisabled: boolean;
  } {
    const title = t.certification?.title || 'Certification';
    const date = (value?: string | null) => value
      ? new Date(value).toLocaleDateString(this.languageService.currentCode.toLowerCase(), { day: 'numeric', month: 'long', year: 'numeric' })
      : '';
    const msg = (key: string, params: Record<string, string> = {}) => this.languageService.msg(key, params);

    switch (certificationState(me)) {
      case 'valid':
        return { color: 'success', label: msg('cert_valid_until', { date: date(me.certificationExpiresAt) }),
          buttonText: msg('photo_cert_btn_done'), icon: 'shield-checkmark-outline', isCert: true, hasNotification: false, isDisabled: true };
      case 'renewal_open':
        return { color: 'warning', label: msg('cert_renew_open', { date: date(me.certificationExpiresAt) }),
          buttonText: msg('photo_cert_btn_renew'), icon: 'shield-outline', isCert: true, hasNotification: true, isDisabled: false };
      case 'renewal_pending':
        return { color: 'success', label: msg('cert_renewal_pending'),
          buttonText: msg('photo_cert_btn_done'), icon: 'time-outline', isCert: true, hasNotification: false, isDisabled: true };
      case 'pending_approval':
        return { color: 'medium', label: msg('cert_pending'),
          buttonText: msg('photo_cert_btn_pending'), icon: 'time-outline', isCert: false, hasNotification: false, isDisabled: true };
      case 'revision':
        return { color: 'danger',
          label: me.adminCertificationFeedback
            ? msg('cert_rejected', { reason: me.adminCertificationFeedback })
            : msg('cert_revision_required'),
          buttonText: msg('photo_cert_btn'), icon: 'alert-circle-outline', isCert: false, hasNotification: true, isDisabled: false };
      case 'expired':
        return { color: 'danger', label: msg('cert_expired'),
          buttonText: msg('photo_cert_btn_expired'), icon: 'camera-outline', isCert: false, hasNotification: false, isDisabled: false };
      default: // none, pending_photo
        return { color: 'tertiary', label: title, buttonText: msg('photo_cert_btn'), icon: 'camera-outline', isCert: false, hasNotification: false, isDisabled: false };
    }
  }

  /**
   * Single entry point of the certification button:
   * opens the modal with the current user.
   */
  async openCertificationModal(me: WorkerPrivateProfile) {
    try {
      const status = me.certificationRequest?.status;
      // A renewal (status CERTIFIED) or a first request starts with a new verification code
      let current = me;
      if (!me.certificationRequest?.verificationCode || status === CertificationStatus.NOT_CERTIFIED || status === CertificationStatus.CERTIFIED) {
        // The modal shows the code just created: the profile returned by the request, not the one before it
        current = await this.workerAccountService.requestCertification();
      }

      await this.presentModal(current);

    } catch (err) {
      console.error('Certification request failed', err);
    }
  }

  /**
   * Creates and presents the Ionic modal.
   */
  async presentModal(me: WorkerPrivateProfile) {
    const modal = await this.modalController.create({
      component: CertificationModalComponent,
      componentProps: {
        verificationCode: me.certificationRequest?.verificationCode ?? me.verificationCode,
        adminMessage: me.adminCertificationFeedback
      }
    });

    await modal.present();

    const { data, role } = await modal.onDidDismiss();
    if (role === 'submitted' && data?.file) {
      const formData = new FormData();
      formData.append('file', data.file);

      try {
        // The service emits the updated profile
        await this.workerAccountService.uploadCertificationPhoto(formData);
      } catch (err) {
        console.error('Certification photo upload failed', err);
      }
    }
  }

  /** Opens the public page of the profile (reviews are flagged from there); back comes here. */
  viewMyProfile(me: WorkerPrivateProfile) {
    this.router.navigate(['/profile'], { queryParams: { id: me.id }, state: { from: this.router.url } });
  }

  // ── Age certification ────────────────────────────────────────────────────

  /**
   * Button next to the photo certification one, with the same logic: same colors, and disabled while there is
   * nothing to do (certified, or waiting for the admins); open when there is something to send or to read.
   */
  ageBadge(me: WorkerPrivateProfile): { color: string; icon: string; text: string; hint: string; alert: boolean; disabled: boolean } {
    if (me.ageCertified) {
      return {color: 'success', icon: 'shield-checkmark', text: 'age_cert_btn_done', hint: 'age_cert_done', alert: false, disabled: true};
    }
    switch (me.ageVerification?.status) {
      case 'PENDING_APPROVAL':
        return {color: 'medium', icon: 'time-outline', text: 'age_cert_btn_pending', hint: 'age_cert_pending', alert: false, disabled: true};
      case 'REJECTED':
      case 'NOT_CERTIFIED':
        return {color: 'danger', icon: 'alert-circle-outline', text: 'age_cert_btn', hint: 'age_cert_refused', alert: true, disabled: false};
      default:
        // Required to publish the profile: red like the missing items of the banner
        return {color: 'danger', icon: 'id-card-outline', text: 'age_cert_btn', hint: 'age_cert_hint', alert: true, disabled: false};
    }
  }

  readonly addressMax = InputLimits.ADDRESS_MAX;

  /** Presence calendar: a save under way, and the last error (the calendar then goes back to the saved one). */
  presenceBusy = false;
  presenceError = false;

  readonly ageDisplays: AgeDisplay[] = ['REAL', 'CHOSEN', 'HIDDEN'];
  readonly chosenAgeBounds = {min: 18, max: 99};
  chosenAgeErrorKey: string | null = null;

  /** Real, chosen or hidden age. A chosen age is asked first (the server refuses CHOSEN without one). */
  async setAgeDisplay(display: AgeDisplay) {
    this.profileForm.ageDisplay = display;
    if (display === 'CHOSEN' && this.profileForm.chosenAge == null) return;
    await this.updateProfileField('ageDisplay', display);
  }

  async saveChosenAge(value: string | number | null | undefined) {
    const age = Number(value);
    if (!Number.isInteger(age) || age < this.chosenAgeBounds.min || age > this.chosenAgeBounds.max) {
      this.chosenAgeErrorKey = 'age_chosen_invalid';
      return;
    }
    this.chosenAgeErrorKey = null;
    this.profileForm.chosenAge = age;
    try {
      await this.workerAccountService.updateProfile({chosenAge: age, ageDisplay: 'CHOSEN'});
      this.lastServerState.chosenAge = age;
      this.lastServerState.ageDisplay = 'CHOSEN';
    } catch (error) {
      console.error('Update failed for chosenAge', error);
      this.chosenAgeErrorKey = 'age_chosen_invalid';
    }
  }

  async openAgeCertification(me: WorkerPrivateProfile) {
    const modal = await this.modalController.create({
      component: AgeCertificationModalComponent,
      componentProps: {state: me.ageVerification ?? null, certified: !!me.ageCertified},
      cssClass: 'age-certification-modal'
    });
    await modal.present();
  }

  // Languages

  isLanguageAlreadyAdded(code: string): boolean {
    return this.profileLanguages.some(l => l.language === code);
  }

  async addLanguage() {
    if (!this.newLangCode || !this.newLangLevel) return;

    const newItem = {
      language: this.newLangCode,
      level: this.newLangLevel
    };

    this.profileLanguages = sortByMastery([...this.profileLanguages, newItem]);
    this.newLangCode = null;
    this.newLangLevel = null;

    await this.saveLanguages();
  }

// Remove a language
  async removeLanguage(index: number) {
    this.profileLanguages.splice(index, 1);
    await this.saveLanguages();
  }

// Appel Backend
  private async saveLanguages() {
    await this.workerAccountService.updateSpokenLanguages(this.profileLanguages);
  }

  // ── Value modification ─────────────────────────────────────────────────────────

  async toggleService(me: WorkerPrivateProfile, serviceId: number, event: any) {
    const isChecked = event.detail.checked;
    let updatedServices = [...(me.servicesId || [])];

    if (isChecked) {
      if (!updatedServices.includes(serviceId)) {
        updatedServices.push(serviceId);
      }
    } else {
      updatedServices = updatedServices.filter(s => s !== serviceId);
    }

    await this.workerAccountService.updateServices(updatedServices);
  }

  async toggleAvailable(currentAvailability: boolean) {
    await this.workerAccountService.setAvailability(currentAvailability);
  }

  async toggleVisible(currentVisibility: boolean){
    await this.workerAccountService.setVisibility(currentVisibility);
  }

  // ── Refresh: back to the top of the gallery, a few times a day ─────────────

  refreshStatus: RefreshStatus | null = null;
  refreshing = false;
  refreshMessage: { key: string; ok: boolean; params?: Record<string, string | number> } | null = null;

  get refreshesLeft(): number {
    return this.refreshStatus ? Math.max(0, this.refreshStatus.max - this.refreshStatus.used) : 0;
  }

  /** "Next move up possible in 3 h 20 min" (or "in 12 min"); kept current by a timer while refreshes are used up. */
  refreshNextText(): string {
    const delay = refreshDelay(this.refreshStatus?.nextAvailableAt);
    if (!delay) return '';
    return delay.hours > 0
      ? this.languageService.msg('refresh_next_hours', { hours: delay.hours, minutes: delay.minutes })
      : this.languageService.msg('refresh_next_minutes', { minutes: delay.minutes });
  }

  private refreshTimer?: ReturnType<typeof setInterval>;

  /** While no refresh is left: redraw the delay every 30 s, and reload the status once it is over. */
  private watchRefreshDelay(): void {
    clearInterval(this.refreshTimer);
    if (!this.refreshStatus?.nextAvailableAt) return;
    this.refreshTimer = setInterval(() => {
      if (!refreshDelay(this.refreshStatus?.nextAvailableAt)) {
        clearInterval(this.refreshTimer);
        void this.loadRefreshStatus();
      }
    }, 30_000);
  }

  ngOnDestroy(): void {
    clearInterval(this.refreshTimer);
  }

  private async loadRefreshStatus(): Promise<void> {
    try {
      this.refreshStatus = await this.workerAccountService.getRefreshStatus();
      this.watchRefreshDelay();
    } catch (err) {
      console.warn('Could not load the refresh status', err);
    }
  }

  /**
   * Banner about inactivity, only while the advertiser shows as online and visible (otherwise visitors do not
   * see the profile as available anyway): the date it turns unavailable, or that it already is.
   */
  inactivity(me: WorkerPrivateProfile): { inactive: boolean; date: string } | null {
    if (!me.available || me.hidden) return null;
    const state = inactivityState(me.inactiveFrom, me.lastRefreshed);
    if (!state) return null;
    const date = state.from.toLocaleString(localeOf(this.languageService.currentCode),
      { weekday: 'long', day: 'numeric', month: 'long', hour: '2-digit', minute: '2-digit' });
    return { inactive: state.inactive, date };
  }

  /** Opens the refresh window (short message of the card + emojis), then moves the profile back up. */
  async refreshGallery(me: WorkerPrivateProfile): Promise<void> {
    if (this.refreshing || !this.refreshStatus || this.refreshesLeft === 0) return;
    const modal = await this.modalController.create({
      component: RefreshModalComponent,
      cssClass: 'refresh-modal',
      componentProps: { message: me.shortDescription ?? '', left: `${this.refreshesLeft}/${this.refreshStatus.max}` }
    });
    await modal.present();
    const { data } = await modal.onWillDismiss<{ shortDescription: string }>();
    if (!data) return;
    this.refreshing = true;
    this.refreshMessage = null;
    try {
      const { done, status } = await this.workerAccountService.refreshGallery(data.shortDescription);
      this.refreshStatus = status;
      this.watchRefreshDelay();
      this.refreshMessage = done ? { key: 'refresh_done', ok: true } : { key: 'refresh_used', ok: false };
    } catch (err) {
      console.warn('Refresh failed', err);
      this.refreshMessage = { key: 'refresh_error', ok: false };
    } finally {
      this.refreshing = false;
    }
  }

  /**
   * Phone: digits and spaces, with an optional leading "+".
   * The field is corrected while typing (ionInput); on leaving the field (ionChange)
   * the number is confirmed with a code received by SMS (sendPhoneCode), which saves it.
   */
  async onPhoneInput(event: CustomEvent): Promise<void> {
    const input = event.target as HTMLIonInputElement;
    const raw = String((event as any).detail?.value ?? '');
    const cleaned = sanitizePhoneTyping(raw);
    this.profileForm.phone = cleaned;
    if (cleaned !== raw) {
      // When the cleaned value did not change since the previous keystroke,
      // ion-input does not re-render: fix the native <input> directly.
      input.value = cleaned;
      const native = await input.getInputElement();
      native.value = cleaned;
    }
  }

  /** Message key explaining why a video could not be processed. */
  videoFailureKey(video: VideoItem): string {
    switch (video.failureReason) {
      case 'VIDEO_TOO_LONG': return 'video_too_long';
      case 'VIDEO_UNREADABLE': return 'video_unreadable';
      default: return 'video_processing_failed';
    }
  }

  /** How the number typed is read (Swiss, unknown country), shown under the field; null for a prefixed one. */
  get phoneReading(): string | null {
    const reading = phoneReading(parsePhone(this.profileForm.phone));
    return reading ? this.languageService.msg(reading.key, { phone: reading.phone }) : null;
  }

  // ── Phone confirmed by SMS (required to publish) ─────────────────────────

  phoneCode = '';
  protected readonly formatPhone = formatPhone;
  phoneBusy = false;
  phoneErrorKey: string | null = null;
  phoneErrorParams: Record<string, string> = {};

  /** The number typed, in the stored form (E.164, or digits for an unknown country). */
  private get typedPhone(): string {
    return parsePhone(this.profileForm.phone)?.value ?? sanitizePhone(this.profileForm.phone ?? '');
  }

  /** The number typed is the profile's, already confirmed. */
  phoneIsVerified(me: WorkerPrivateProfile): boolean {
    return !!me.phoneVerified && !!me.phone && this.typedPhone === me.phone;
  }

  /** The number changes only with a code received by SMS: the code goes to the number typed. */
  async sendPhoneCode() {
    const phone = this.typedPhone;
    if (!phone || this.phoneBusy) return;
    await this.phoneRequest(async () => {
      await this.workerAccountService.sendPhoneCode(phone, this.languageService.currentCode.toLowerCase());
      this.phoneCode = '';
    });
  }

  async confirmPhoneCode() {
    const code = this.phoneCode.replace(/\s/g, '');
    if (!/^\d{6}$/.test(code) || this.phoneBusy) {
      this.phoneErrorKey = 'phone_err_CODE_FORMAT';
      return;
    }
    await this.phoneRequest(async () => {
      const me = await this.workerAccountService.confirmPhoneCode(code);
      this.phoneCode = '';
      this.lastServerState.phone = me.phone;
      this.profileForm.phone = formatPhone(me.phone);
    });
  }

  /** Gives up the new number: the field shows the profile's number again. */
  async cancelPhoneCode() {
    await this.phoneRequest(async () => {
      const me = await this.workerAccountService.cancelPhoneCode();
      this.phoneCode = '';
      this.profileForm.phone = formatPhone(me.phone);
    });
  }

  private async phoneRequest(action: () => Promise<void>) {
    this.phoneBusy = true;
    this.phoneErrorKey = null;
    try {
      await action();
    } catch (err) {
      const error = (err as HttpErrorResponse)?.error;
      const reason = typeof error?.reason === 'string' ? error.reason : null;
      this.phoneErrorKey = reason ? `phone_err_${reason}` : 'phone_err_generic';
      this.phoneErrorParams = { n: String(error?.attemptsLeft ?? '') };
    } finally {
      this.phoneBusy = false;
    }
  }

  /**
   * Saves the birthdate once the field is left. A half-typed date (the native input then reports bad input)
   * or an impossible one is not sent: the field keeps what was typed and shows why.
   */
  async saveBirthdate(event: Event) {
    const native = await (event.target as HTMLIonInputElement | null)?.getInputElement?.();
    const value = (native?.value ?? this.profileForm.birthdate ?? '') as string;
    if (native?.validity?.badInput) {
      this.birthdateErrorKey = 'birthdate_invalid';
      return;
    }
    this.birthdateErrorKey = birthdateError(value);
    if (this.birthdateErrorKey) return;
    this.profileForm.birthdate = value;
    await this.updateProfileField('birthdate', value);
  }

  async updateProfileField(field: keyof WorkerProfileUpdate, value: any) {
    if (this.lastServerState[field] === value) {
      return;
    }

    try {
      await this.workerAccountService.updateProfile({ [field]: value });
      this.lastServerState[field] = value;
    } catch (error) {
      console.error(`Update failed for ${field}`, error);
      (this.profileForm as any)[field] = this.lastServerState[field];
    }
  }

  // ── Photos ────────────────────────────────────────────────────────────────

  // Files dragged from the computer: the whole page accepts them (switching to the media tab)

  @HostListener('window:dragenter', ['$event'])
  onWindowDragEnter(event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    if (isOverlayOpen()) return; // a modal (certification) takes the files, not the page
    this.fileDragDepth++;
    this.isFileDragOnPage = true;
    this.activeTab = 'photos';
  }

  @HostListener('window:dragover', ['$event'])
  onWindowDragOver(event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault(); // otherwise the browser opens the file
    if (event.dataTransfer) event.dataTransfer.dropEffect = isOverlayOpen() ? 'none' : 'copy';
  }

  @HostListener('window:dragleave', ['$event'])
  onWindowDragLeave(event: DragEvent) {
    if (!isFileDrag(event)) return;
    this.fileDragDepth = Math.max(0, this.fileDragDepth - 1);
    if (this.fileDragDepth === 0) this.isFileDragOnPage = false;
  }

  @HostListener('window:drop', ['$event'])
  async onWindowDrop(event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    this.fileDragDepth = 0;
    this.isFileDragOnPage = false;
    if (isOverlayOpen()) return; // dropped beside the modal's drop zone: ignored
    await this.processAndUploadFiles(Array.from(event.dataTransfer?.files ?? []));
  }

  async onFileSelected(event: any) {
    const files = event.target.files;
    if (files && files.length > 0) {
      await this.processAndUploadFiles(Array.from(files));
    }
    event.target.value = '';
  }

  private async processAndUploadFiles(fileList: File[]) {
    const { accepted, refused } = splitUploadable(fileList);
    this.uploadMessage = refused.length
      ? this.languageService.msg('media_unsupported', { names: refused.map(f => f.name).join(', ') })
      : null;
    if (accepted.length) await this.workerAccountService.uploadMedia(accepted);
  }

  fileSizeLabel(bytes: number | null | undefined, t: any): string {
    return formatFileSize(bytes, siteLanguageTag(), {
      kb: t.profile_management?.media?.unit_kb || 'KB', mb: t.profile_management?.media?.unit_mb || 'MB' });
  }

  async setMain(photo: PhotoItem) {
    await this.workerAccountService.setMainPhoto(photo.id);
  }

  async deletePhoto(photo: PhotoItem) {
    await this.workerAccountService.deletePhoto(photo.id);
  }

  async deleteVideo(video: VideoItem){
    await this.workerAccountService.deleteVideo(video.id);
  }

  deletingAllMedia = false;

  /** Every published photo and video at once, after a confirmation (the account itself cannot be deleted). */
  async deleteAllMedia(): Promise<void> {
    if (this.deletingAllMedia || !confirm(this.languageService.msg('media_delete_all_confirm'))) return;
    this.deletingAllMedia = true;
    try {
      await this.workerAccountService.deleteAllMedia();
    } catch (err) {
      console.warn('Could not delete all media', err);
      alert(this.languageService.msg('media_delete_all_error'));
    } finally {
      this.deletingAllMedia = false;
    }
  }

  // Photos moved inside the page (CDK drag and drop: mouse and touch)

  /** Dropped on the profile photo slot: becomes the profile photo and stays in the gallery. */
  async onAvatarDrop(event: CdkDragDrop<unknown>) {
    const photo = event.item.data as PhotoItem & { isMain: boolean };
    if (!photo || photo.isMain) return;
    try {
      await this.setMain(photo);
    } catch (error) {
      console.error('Could not set the profile photo', error);
    }
  }

  /** Reordered inside the gallery: the new order is saved, and restored if the server refuses it. */
  async onGalleryDrop(event: CdkDragDrop<(PhotoItem & { isMain: boolean })[]>) {
    if (event.previousContainer !== event.container || event.previousIndex === event.currentIndex) return;
    const before = [...this.photos];
    moveItemInArray(this.photos, event.previousIndex, event.currentIndex);
    try {
      await this.workerAccountService.reorderPhotos(this.photos.map(p => p.id));
    } catch (error) {
      console.error('Could not save the photo order', error);
      this.photos = before;
    }
  }

  // ── Settings ──────────────────────────────────────────────────────────────

  async handleSettingsSave(event: any) {
    const { payload, setLoading, setSuccess, setError } = event;

    try {
      await this.accountService.updateSettings(payload);
      setSuccess(this.languageService.msg('settings_saved'));
    } catch (err: any) {
      setError(this.languageService.msg(settingsErrorKey(err)));
    } finally {
      setLoading(false);
    }
  }

  handleSubscriptionClick() {
  }

  // ── Helpers ───────────────────────────────────────────────────────────────

  get subscriptionHoursLeft$(): Observable<number> {
    return this.currentUser$.pipe(
      map(profile => {
        if (!profile || !profile.expirationDate) {
          return 0;
        }

        const expiryTime = new Date(profile.expirationDate).getTime();
        const currentTime = new Date().getTime();
        const diffInMs = expiryTime - currentTime;
        const hoursLeft = Math.floor(diffInMs / (1000 * 60 * 60));

        return hoursLeft > 0 ? hoursLeft : 0;
      })
    );
  }

  get subscriptionColor$(): Observable<string> {
    return this.subscriptionHoursLeft$.pipe(
      map(hours => {
        if (hours <= 24) return 'danger';
        if (hours <= 168) return 'warning';
        return 'success';
      })
    );
  }

  get subscriptionLabel$(): Observable<string> {
    return this.subscriptionHoursLeft$.pipe(
      map(hours => {
        if (hours <= 0) {
          return this.languageService.msg('subscription_expired');
        }

        if (hours > 48) {
          const days = Math.floor(hours / 24);
          return this.languageService.msg(days > 1 ? 'days_left_other' : 'days_left_one', { n: days });
        }

        return this.languageService.msg(hours > 1 ? 'hours_left_other' : 'hours_left_one', { n: hours });
      })
    );
  }

  /** "Storage used: 12.3 MB of 50 MB (25 %)" and the bar value (0..1). */
  storageLabel(usage: StorageUsage): string {
    const format = new Intl.NumberFormat(siteLanguageTag(), { maximumFractionDigits: 1 });
    const mb = (bytes: number) => format.format(bytes / (1024 * 1024));
    return this.languageService.msg('storage_used', {
      used: mb(usage.usedBytes), total: mb(usage.maxBytes), percent: Math.round(this.storageRatio(usage) * 100)
    });
  }

  storageRatio(usage: StorageUsage): number {
    return usage.maxBytes > 0 ? Math.min(1, usage.usedBytes / usage.maxBytes) : 0;
  }

  protected readonly isNaN = isNaN;
  protected readonly BODY_TYPES_LIST = BODY_TYPES_LIST;
  protected readonly HAIR_COLOR_LIST = HAIR_COLOR_LIST;
  protected readonly EYES_COLOR_LIST = EYES_COLOR_LIST;
}

/** Keeps digits only, plus an optional leading "+". */
