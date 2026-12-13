import {ChangeDetectionStrategy, Component} from '@angular/core';
import {CommonModule} from '@angular/common';
import {IonBadge, IonButton, IonIcon, ModalController} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {
  cameraOutline, checkmarkOutline, chevronBackOutline, chevronForwardOutline, closeOutline, idCardOutline
} from 'ionicons/icons';
import {combineLatest, firstValueFrom, map, Observable} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AgeVerificationRequest} from '../../models/common.model';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';
import {birthdateCheck} from '../../utils/age-review';
import {CertificationFilter, CertificationRow, certificationRows, profileImages, referenceImages, rowImages} from '../../utils/certification-rows';
import {AGE_REFUSAL_REASONS, PHOTO_REFUSAL_REASONS} from '../../utils/refusal-reasons';
import {AgeReviewModalComponent} from '../age-review-modal/age-review-modal.component';
import {ImageViewerComponent} from '../image-viewer/image-viewer.component';
import {PrivateThumbComponent} from '../private-thumb/private-thumb.component';
import {RefusalModalComponent} from '../refusal-modal/refusal-modal.component';
import {AdminDashboardContext} from '../admin-dashboard/admin-dashboard.context';

/**
 * Certifications tab of the admin dashboard: photo and age requests waiting for an admin, in one list. Each row shows
 * the request's images next to the current profile photos and can be accepted or refused from there; a click on the
 * row opens the full review (locked for this admin while it is open).
 */
@Component({
  selector: 'admin-certifications',
  templateUrl: './admin-certifications.component.html',
  styleUrls: ['./admin-certifications.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, IonBadge, IonButton, IonIcon, ImageViewerComponent, PrivateThumbComponent]
})
export class AdminCertificationsComponent {
  /** Photo and age requests together, filtered by kind (oldest first: the first one waited the longest). */
  readonly certificationRows$: Observable<CertificationRow[]>;
  readonly referenceImages = referenceImages;
  readonly profileImages = profileImages;
  readonly adminDateTime = ADMIN_DATE_TIME;
  rowBusy = false;
  viewerUrls: string[] | null = null;
  viewerIndex = 0;
  viewerCaptions: string[] = [];
  private readonly today = new Date().toISOString().slice(0, 10);

  constructor(protected ctx: AdminDashboardContext, private adminService: AdminService, private authService: AuthService,
              private modalController: ModalController, protected languageService: LanguageManagerService) {
    addIcons({ cameraOutline, checkmarkOutline, chevronBackOutline, chevronForwardOutline, closeOutline, idCardOutline });
    const photoRequests$ = this.adminService.pendingCertificationRequests$.pipe(
      map(requests => [...(requests || [])].sort((a, b) =>
        new Date(a.processedAt || 0).getTime() - new Date(b.processedAt || 0).getTime())));
    this.certificationRows$ = combineLatest([photoRequests$, this.adminService.pendingAgeVerifications$, ctx.certificationFilter$]).pipe(
      map(([photo, age, filter]) => certificationRows(photo, age || [], filter)));
  }

  get certificationFilter(): CertificationFilter { return this.ctx.certificationFilter$.value; }
  set certificationFilter(value: CertificationFilter) { this.ctx.certificationFilter$.next(value || 'all'); }

  /** Caption of the i-th image of the row (reference images first, then the profile photos). */
  rowCaption(row: CertificationRow, i: number): string {
    const references = referenceImages(row).length;
    if (i >= references) return this.languageService.msg('age_review_profile_photos');
    if (row.kind === 'photo') return this.languageService.msg(i === 0 ? 'certification_photo' : 'age_reference');
    return this.languageService.msg(['age_cert_document', 'age_cert_document_back', 'age_cert_selfie'][i] ?? 'age_cert_selfie');
  }

  /** Arrows of the profile photos strip: one view further or back. */
  scrollThumbs(strip: HTMLElement, direction: 1 | -1) {
    strip.scrollBy({ left: direction * strip.clientWidth * 0.8, behavior: 'smooth' });
  }

  openRowImages(row: CertificationRow, index: number) {
    const urls = rowImages(row);
    this.viewerCaptions = urls.map((_, i) => `${row.username} · ${this.rowCaption(row, i)}`);
    this.viewerIndex = index;
    this.viewerUrls = urls;
  }

  declaredIsMinor(declared: string): boolean {
    return birthdateCheck(declared, declared, this.today).state === 'minor';
  }

  /** Age: accepted from the row only with a declared adult birthdate (otherwise the review, to type the right one). */
  canAcceptRow(row: CertificationRow): boolean {
    if (row.kind === 'photo') return true;
    const declared = row.request.declaredBirthdate;
    return !!declared && birthdateCheck(declared, declared, this.today).canApprove;
  }

  async acceptRow(row: CertificationRow) {
    if (this.rowBusy || !this.canAcceptRow(row)) return;
    const question = row.kind === 'age'
      ? this.languageService.msg('admin_cert_accept_age_confirm', { name: row.username, date: (row.request.declaredBirthdate ?? '').split('-').reverse().join('.') })
      : this.languageService.msg('admin_cert_accept_photo_confirm', { name: row.username, code: row.request.verificationCode ?? '' });
    if (!confirm(question)) return;
    await this.decideRow(row, true, '');
  }

  /** Refuse from the row: a small modal with the same ready-made reasons as the review of that kind. */
  async refuseRow(row: CertificationRow) {
    if (this.rowBusy) return;
    const modal = await this.modalController.create({
      component: RefusalModalComponent,
      componentProps: {
        title: `${this.languageService.msg('admin_cert_refuse')} — ${row.username}`,
        reasons: row.kind === 'age' ? AGE_REFUSAL_REASONS : PHOTO_REFUSAL_REASONS,
      },
      cssClass: 'refusal-modal',
    });
    await modal.present();
    const { data, role } = await modal.onWillDismiss<string>();
    if (role !== 'refuse' || !data?.trim()) return;
    await this.decideRow(row, false, data.trim());
  }

  private async decideRow(row: CertificationRow, approved: boolean, reason: string) {
    this.rowBusy = true;
    try {
      if (row.kind === 'age') {
        await this.adminService.decideAgeVerification(row.id, approved
          ? { approved: true, documentBirthdate: row.request.declaredBirthdate ?? undefined }
          : { approved: false, comment: reason });
      } else {
        await firstValueFrom(this.adminService.verifyCertification(row.id, approved, reason));
      }
    } catch (err) {
      console.error('Could not decide the certification', err);
      alert(this.languageService.msg((err as { status?: number })?.status === 409 ? 'admin_request_locked' : 'admin_action_error'));
    } finally {
      this.rowBusy = false;
    }
  }

  openCertificationRow(row: CertificationRow) {
    if (row.kind === 'photo') this.ctx.reviewPhotoCertification(row.request);
    else this.openAgeReview(row.request);
  }

  /** Age verification: locked for this admin while the review is open (released when closed without a decision). */
  private async openAgeReview(request: AgeVerificationRequest) {
    const tokenData = this.authService.getDecodedToken();
    const currentAdminId = tokenData?.id || tokenData?.userId;
    if (request.underReview && request.lockedByAdminId && request.lockedByAdminId !== currentAdminId) {
      alert(this.languageService.msg('admin_request_locked'));
      return;
    }
    try {
      const locked = await this.adminService.lockAgeVerification(request.id);
      const modal = await this.modalController.create({
        component: AgeReviewModalComponent,
        componentProps: { request: locked },
        cssClass: 'age-review-modal'
      });
      await modal.present();
    } catch (err) {
      console.error('Could not open the age verification', err);
      alert(this.languageService.msg('admin_request_locked'));
    }
  }
}
