import {ChangeDetectionStrategy, ChangeDetectorRef, Component, HostListener, Input, OnDestroy} from '@angular/core';
import {CommonModule} from '@angular/common';
import {firstValueFrom} from 'rxjs';
import {IonButton, IonButtons, IonContent, IonHeader, IonTitle, IonToolbar, ModalController} from '@ionic/angular';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {CertificationRequest} from '../../models/common.model';
import {WorkerPrivateProfile} from '../../models/user.model';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';
import {PHOTO_REFUSAL_REASONS} from '../../utils/refusal-reasons';
import {RefusalReasonsComponent} from '../refusal-reasons/refusal-reasons.component';
import {PrivateThumbComponent} from '../private-thumb/private-thumb.component';
import {ImageViewerComponent} from '../image-viewer/image-viewer.component';

/**
 * Review of a photo certification by an admin: the photo holding the code, the code expected on it, and the current
 * profile photos to compare the face. Opened by AdminDashboardContext: for review (the request is locked for this
 * admin until the modal closes) or read-only (a request already approved or refused, with its refusal reason).
 * Dismissed with the role 'profile' when the admin asks for the advertiser's profile.
 */
@Component({
  selector: 'app-photo-review-modal',
  templateUrl: './photo-review-modal.component.html',
  styleUrls: ['./photo-review-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, IonButton, IonButtons, IonContent, IonHeader, IonTitle, IonToolbar,
    RefusalReasonsComponent, PrivateThumbComponent, ImageViewerComponent]
})
export class PhotoReviewModalComponent implements OnDestroy {
  @Input({required: true}) request!: CertificationRequest;
  @Input({required: true}) details!: WorkerPrivateProfile;
  /** An already reviewed request: no decision, and nothing to unlock. */
  @Input() readOnly = false;

  readonly photoRefusalReasons = PHOTO_REFUSAL_REASONS;
  readonly adminDateTime = ADMIN_DATE_TIME;
  comment = '';
  busy = false;
  private decided = false;
  viewerUrls: string[] | null = null;
  viewerIndex = 0;

  constructor(private adminService: AdminService, private modalController: ModalController,
              private cdr: ChangeDetectorRef, protected languageService: LanguageManagerService) {}

  /** The certification photo first, the reference of the certified age, then the profile photos (viewer order). */
  get images(): string[] {
    const references = [this.request.certificationPhotoUrl, this.request.ageReferenceUrl].filter((u): u is string => !!u);
    return [...references, ...(this.details.photos ?? []).map(p => p.mainThumbUrl)];
  }

  openImage(url: string | undefined) {
    const images = this.images;
    this.viewerIndex = Math.max(0, images.indexOf(url ?? ''));
    this.viewerUrls = images;
  }

  async decide(approved: boolean) {
    const comment = this.comment.trim();
    if (this.busy || (!approved && !comment)) return;
    this.busy = true;
    try {
      await firstValueFrom(this.adminService.verifyCertification(this.request.id, approved, comment));
      this.decided = true;
      await this.modalController.dismiss(null, 'decided');
    } catch (err) {
      console.error('Certification processing failed', err);
      alert(this.languageService.msg('admin_request_error'));
    } finally {
      this.busy = false;
      this.cdr.markForCheck();
    }
  }

  openProfile() {
    this.modalController.dismiss(null, 'profile');
  }

  close() {
    this.modalController.dismiss();
  }

  ngOnDestroy() {
    this.release();
  }

  /** Back to the other admins when closed without a decision (whatever closed it: button, backdrop, page left). */
  @HostListener('window:beforeunload')
  release() {
    if (!this.readOnly && !this.decided) {
      this.decided = true; // released once
      this.adminService.unlockCertificationReview(this.request.id).subscribe({ error: () => undefined });
    }
  }
}
