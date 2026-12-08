import {ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {HttpErrorResponse} from '@angular/common/http';
import {ModalController} from '@ionic/angular';
import {IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonTitle, IonToolbar} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {
  alertCircleOutline, checkmarkCircleOutline, closeCircleOutline, contrastOutline, refreshOutline, searchOutline,
  sunnyOutline, warningOutline
} from 'ionicons/icons';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AgeVerificationRequest} from '../../models/common.model';
import {ageOn, birthdateCheck, ImageAdjust, imageStyle, NEUTRAL_ADJUST, panBy, zoomBy} from '../../utils/age-review';
import {ImageViewerComponent} from '../image-viewer/image-viewer.component';

/**
 * Review of an age verification by an admin: the identity document and the selfie side by side, with tools to read
 * them (zoom, rotation, brightness, contrast), the profile photos to compare the face, and a check of the birthdate
 * read on the document against the declared one. The request is locked while it is open.
 */
@Component({
  selector: 'app-age-review-modal',
  templateUrl: './age-review-modal.component.html',
  styleUrls: ['./age-review-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, FormsModule, IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonTitle, IonToolbar, ImageViewerComponent]
})
export class AgeReviewModalComponent implements OnInit, OnDestroy {
  @Input({required: true}) request!: AgeVerificationRequest;

  readonly slots: ('document' | 'selfie')[] = ['document', 'selfie'];
  documentSrc = '';
  selfieSrc = '';
  adjust: Record<'document' | 'selfie', ImageAdjust> = {document: {...NEUTRAL_ADJUST}, selfie: {...NEUTRAL_ADJUST}};
  /** Profile photo shown next to the selfie (index in request.profilePhotoUrls). */
  photoIndex = 0;

  documentBirthdate = '';
  reason = '';
  busy = false;
  errorKey: string | null = null;
  readonly today = new Date().toISOString().slice(0, 10);
  readonly quickReasons = ['age_review_reason_blurry', 'age_review_reason_no_document', 'age_review_reason_other_person',
    'age_review_reason_expired', 'age_review_reason_minor'];

  private decided = false;

  constructor(
    private modalController: ModalController,
    private adminService: AdminService,
    private cdr: ChangeDetectorRef,
    protected languageService: LanguageManagerService
  ) {
    addIcons({alertCircleOutline, checkmarkCircleOutline, closeCircleOutline, contrastOutline, refreshOutline, searchOutline, sunnyOutline, warningOutline});
  }

  async ngOnInit() {
    try {
      [this.documentSrc, this.selfieSrc] = await Promise.all([
        this.adminService.loadCertificationPhoto(this.request.documentUrl),
        this.adminService.loadCertificationPhoto(this.request.selfieUrl)
      ]);
    } catch (err) {
      console.error('Could not load the age verification images', err);
      this.errorKey = 'age_review_images_error';
    }
    this.cdr.markForCheck();
  }

  styleOf(slot: 'document' | 'selfie') {
    return imageStyle(this.adjust[slot]);
  }

  zoom(slot: 'document' | 'selfie', step: number) {
    this.adjust[slot] = zoomBy(this.adjust[slot], step);
  }

  onWheel(slot: 'document' | 'selfie', event: WheelEvent) {
    event.preventDefault();
    this.zoom(slot, event.deltaY < 0 ? 0.25 : -0.25);
  }

  // A zoomed image moves with the mouse (or a finger); a click without moving opens it full size
  protected drag: { slot: 'document' | 'selfie'; x: number; y: number; moved: boolean } | null = null;

  onPointerDown(slot: 'document' | 'selfie', event: PointerEvent) {
    (event.currentTarget as Element).setPointerCapture?.(event.pointerId);
    this.drag = {slot, x: event.clientX, y: event.clientY, moved: false};
  }

  onPointerMove(event: PointerEvent, frame: HTMLElement) {
    const d = this.drag;
    if (!d) return;
    const dx = event.clientX - d.x;
    const dy = event.clientY - d.y;
    if (!d.moved && Math.abs(dx) + Math.abs(dy) < 4) return;
    this.drag = {...d, x: event.clientX, y: event.clientY, moved: true};
    this.adjust[d.slot] = panBy(this.adjust[d.slot], dx, dy, frame.clientWidth, frame.clientHeight);
  }

  onPointerUp() {
    const d = this.drag;
    this.drag = null;
    if (d && !d.moved) this.openViewer(d.slot === 'document' ? 0 : 1);
  }

  /** Full-size view: document, selfie, then the profile photos. */
  viewerUrls: string[] | null = null;
  viewerIndex = 0;

  get allImages(): string[] {
    return [this.request.documentUrl, this.request.selfieUrl, ...this.request.profilePhotoUrls];
  }

  get allCaptions(): string[] {
    const photo = this.languageService.msg('age_review_profile_photos');
    return [this.languageService.msg('age_cert_document'), this.languageService.msg('age_cert_selfie'),
      ...this.request.profilePhotoUrls.map(() => photo)];
  }

  openViewer(index: number) {
    this.viewerIndex = index;
    this.viewerUrls = this.allImages;
  }

  /** The declared birthdate is the one on the document: certify with it in one click. */
  get declaredCheck() {
    return this.request.declaredBirthdate
      ? birthdateCheck(this.request.declaredBirthdate, this.request.declaredBirthdate, this.today)
      : null;
  }

  async approveDeclared() {
    const declared = this.request.declaredBirthdate;
    if (this.busy || !declared || !this.declaredCheck?.canApprove) return;
    await this.decide({approved: true, documentBirthdate: declared});
  }

  rotate(slot: 'document' | 'selfie') {
    this.adjust[slot].rotation = (this.adjust[slot].rotation + 90) % 360;
  }

  reset(slot: 'document' | 'selfie') {
    this.adjust[slot] = {...NEUTRAL_ADJUST};
  }

  get declaredAge(): number | null {
    return this.request.declaredBirthdate ? ageOn(this.request.declaredBirthdate, this.today) : null;
  }

  /** What the typed birthdate means: missing, invalid, minor, different from the declared one, or fine. */
  get check() {
    return birthdateCheck(this.documentBirthdate, this.request.declaredBirthdate, this.today);
  }

  addReason(key: string) {
    const text = this.languageService.msg(key);
    this.reason = this.reason.trim() ? `${this.reason.trim()} ${text}` : text;
  }

  async approve() {
    if (this.busy || !this.check.canApprove) return;
    await this.decide({approved: true, documentBirthdate: this.documentBirthdate});
  }

  async refuse() {
    if (this.busy || !this.reason.trim()) return;
    await this.decide({approved: false, comment: this.reason.trim()});
  }

  private async decide(decision: { approved: boolean; documentBirthdate?: string; comment?: string }) {
    this.busy = true;
    this.errorKey = null;
    try {
      await this.adminService.decideAgeVerification(this.request.id, decision);
      this.decided = true;
      await this.modalController.dismiss(null, 'decided');
    } catch (err) {
      const status = (err as HttpErrorResponse)?.status;
      this.errorKey = status === 409 ? 'admin_request_locked' : 'admin_action_error';
    } finally {
      this.busy = false;
      this.cdr.markForCheck();
    }
  }

  close() {
    this.modalController.dismiss();
  }

  ngOnDestroy() {
    [this.documentSrc, this.selfieSrc].filter(u => u.startsWith('blob:')).forEach(u => URL.revokeObjectURL(u));
    // Back to the other admins when closed without a decision
    if (!this.decided) this.adminService.unlockAgeVerification(this.request.id).catch(() => undefined);
  }
}
