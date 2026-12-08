import {ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnDestroy} from '@angular/core';
import {CommonModule} from '@angular/common';
import {HttpErrorResponse} from '@angular/common/http';
import {ModalController} from '@ionic/angular';
import {IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonSpinner, IonTitle, IonToolbar} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {alertCircleOutline, cardOutline, cloudUploadOutline, lockClosedOutline, personCircleOutline, sendOutline, shieldCheckmark, timeOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {WorkerAccountService} from '../../services/worker-account.service';
import {AgeVerificationState} from '../../models/user.model';
import {isFileDrag} from '../../utils/file-drag';

type Slot = 'document' | 'selfie';

/**
 * Age certification of an advertiser: a scan of an identity document and a selfie holding it, both seen only by
 * the admins and deleted once they have decided.
 */
@Component({
  selector: 'app-age-certification-modal',
  templateUrl: './age-certification-modal.component.html',
  styleUrls: ['./age-certification-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonSpinner, IonTitle, IonToolbar]
})
export class AgeCertificationModalComponent implements OnDestroy {
  @Input() state: AgeVerificationState | null = null;
  @Input() certified = false;
  /** Birthdate read on the document of a past certification (hidden while the profile has another date). */
  @Input() certifiedBirthdate: string | null = null;

  /** Certified once, but the birthdate was changed since. */
  get hidden(): boolean {
    return !this.certified && !!this.certifiedBirthdate && this.state?.status === 'CERTIFIED';
  }

  readonly slots: Slot[] = ['document', 'selfie'];
  files: Record<Slot, File | null> = {document: null, selfie: null};
  previews: Record<Slot, string | null> = {document: null, selfie: null};
  dragOver: Slot | null = null;
  wrongFile: Slot | null = null;
  sending = false;
  errorKey: string | null = null;

  constructor(
    private modalController: ModalController,
    private workerAccountService: WorkerAccountService,
    private cdr: ChangeDetectorRef,
    protected languageService: LanguageManagerService
  ) {
    addIcons({alertCircleOutline, cardOutline, cloudUploadOutline, lockClosedOutline, personCircleOutline, sendOutline, shieldCheckmark, timeOutline});
  }

  get pending(): boolean {
    return this.state?.status === 'PENDING_APPROVAL';
  }

  /** Reason of the last refusal (or revocation), shown above the form. */
  get refusal(): string | null {
    const s = this.state;
    return s && (s.status === 'REJECTED' || s.status === 'NOT_CERTIFIED') ? (s.comment ?? null) : null;
  }

  dismiss() {
    this.modalController.dismiss();
  }

  onFileSelected(slot: Slot, event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (file) this.useFile(slot, file);
    input.value = '';
  }

  onDragOver(slot: Slot, event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    event.stopPropagation();
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy';
    this.dragOver = slot;
  }

  onDragLeave(event: DragEvent) {
    const next = event.relatedTarget as Node | null;
    if (next && (event.currentTarget as Node).contains(next)) return;
    this.dragOver = null;
  }

  onDrop(slot: Slot, event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    event.stopPropagation();
    this.dragOver = null;
    const image = Array.from(event.dataTransfer?.files ?? []).find(f => f.type.startsWith('image/'));
    if (image) this.useFile(slot, image);
    else this.wrongFile = slot;
  }

  private useFile(slot: Slot, file: File) {
    this.wrongFile = null;
    this.errorKey = null;
    this.files[slot] = file;
    const old = this.previews[slot];
    if (old) URL.revokeObjectURL(old);
    this.previews[slot] = URL.createObjectURL(file);
    this.cdr.markForCheck();
  }

  async send() {
    const {document, selfie} = this.files;
    if (!document || !selfie || this.sending) return;
    this.sending = true;
    this.errorKey = null;
    try {
      await this.workerAccountService.sendAgeVerification(document, selfie);
      await this.modalController.dismiss(null, 'submitted');
    } catch (err) {
      const status = (err as HttpErrorResponse)?.status;
      this.errorKey = status === 400 ? 'age_cert_bad_image' : status === 409 ? 'age_cert_in_review' : 'age_cert_send_error';
    } finally {
      this.sending = false;
      this.cdr.markForCheck();
    }
  }

  ngOnDestroy() {
    Object.values(this.previews).forEach(url => url && URL.revokeObjectURL(url));
  }
}
