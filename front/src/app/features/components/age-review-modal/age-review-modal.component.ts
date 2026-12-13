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
import {AGE_REFUSAL_REASONS} from '../../utils/refusal-reasons';
import {RefusalReasonsComponent} from '../refusal-reasons/refusal-reasons.component';
type AgeSlot = 'document' | 'documentBack' | 'selfie';

@Component({
  selector: 'app-age-review-modal',
  templateUrl: './age-review-modal.component.html',
  styleUrls: ['./age-review-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [RefusalReasonsComponent, CommonModule, FormsModule, IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonTitle, IonToolbar, ImageViewerComponent]
})
export class AgeReviewModalComponent implements OnInit, OnDestroy {
  @Input({required: true}) request!: AgeVerificationRequest;

  readonly slots: AgeSlot[] = ['document', 'documentBack', 'selfie'];
  src: Record<AgeSlot, string> = {document: '', documentBack: '', selfie: ''};
  adjust: Record<AgeSlot, ImageAdjust> = {document: {...NEUTRAL_ADJUST}, documentBack: {...NEUTRAL_ADJUST}, selfie: {...NEUTRAL_ADJUST}};
  /** Title (message key) of each image. */
  readonly slotTitles: Record<AgeSlot, string> = {
    document: 'age_cert_document', documentBack: 'age_cert_document_back', selfie: 'age_cert_selfie'};
  /** Profile photo shown next to the selfie (index in request.profilePhotoUrls). */
  photoIndex = 0;

  documentBirthdate = '';
  reason = '';
  busy = false;
  errorKey: string | null = null;
  readonly today = new Date().toISOString().slice(0, 10);
  readonly quickReasons = AGE_REFUSAL_REASONS;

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
      const [front, back, selfie] = await Promise.all([
        this.adminService.loadCertificationPhoto(this.request.documentUrl),
        this.adminService.loadCertificationPhoto(this.request.documentBackUrl),
        this.adminService.loadCertificationPhoto(this.request.selfieUrl)
      ]);
      this.src = {document: front, documentBack: back, selfie};
    } catch (err) {
      console.error('Could not load the age verification images', err);
      this.errorKey = 'age_review_images_error';
    }
    this.cdr.markForCheck();
  }

  styleOf(slot: AgeSlot) {
    return imageStyle(this.adjust[slot]);
  }

  zoom(slot: AgeSlot, step: number) {
    this.adjust[slot] = zoomBy(this.adjust[slot], step);
  }

  onWheel(slot: AgeSlot, event: WheelEvent) {
    event.preventDefault();
    this.zoom(slot, event.deltaY < 0 ? 0.25 : -0.25);
  }

  // A zoomed image moves with the mouse (or a finger); a click without moving opens it full size
  protected drag: { slot: AgeSlot; x: number; y: number; moved: boolean } | null = null;

  onPointerDown(slot: AgeSlot, event: PointerEvent) {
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
    if (d && !d.moved) this.openViewer(this.slots.indexOf(d.slot));
  }

  /** Full-size view: document front and back, selfie, then the profile photos. */
  viewerUrls: string[] | null = null;
  viewerIndex = 0;

  get allImages(): string[] {
    return [this.request.documentUrl, this.request.documentBackUrl, this.request.selfieUrl, ...this.request.profilePhotoUrls];
  }

  get allCaptions(): string[] {
    const photo = this.languageService.msg('age_review_profile_photos');
    return [...this.slots.map(slot => this.languageService.msg(this.slotTitles[slot])),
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

  rotate(slot: AgeSlot) {
    this.adjust[slot].rotation = (this.adjust[slot].rotation + 90) % 360;
  }

  reset(slot: AgeSlot) {
    this.adjust[slot] = {...NEUTRAL_ADJUST};
  }

  get declaredAge(): number | null {
    return this.request.declaredBirthdate ? ageOn(this.request.declaredBirthdate, this.today) : null;
  }

  /** What the typed birthdate means: missing, invalid, minor, different from the declared one, or fine. */
  get check() {
    return birthdateCheck(this.documentBirthdate, this.request.declaredBirthdate, this.today);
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
    Object.values(this.src).filter(u => u.startsWith('blob:')).forEach(u => URL.revokeObjectURL(u));
    // Back to the other admins when closed without a decision
    if (!this.decided) this.adminService.unlockAgeVerification(this.request.id).catch(() => undefined);
  }
}
