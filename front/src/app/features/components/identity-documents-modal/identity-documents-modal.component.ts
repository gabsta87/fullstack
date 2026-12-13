import {ChangeDetectionStrategy, ChangeDetectorRef, Component, Input, OnInit} from '@angular/core';
import {CommonModule} from '@angular/common';
import {ModalController} from '@ionic/angular';
import {IonButton, IonButtons, IonContent, IonHeader, IonSpinner, IonTitle, IonToolbar} from '@ionic/angular';
import {firstValueFrom} from 'rxjs';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {IdentityDocumentSet} from '../../models/common.model';
import {PrivateThumbComponent} from '../private-thumb/private-thumb.component';
import {ImageViewerComponent} from '../image-viewer/image-viewer.component';
import {ADMIN_DATE_TIME} from '../../utils/admin-dates';

/**
 * Every sending of an advertiser's identity documents (front, back, selfie), most recent first: kept by law, also
 * for closed accounts. Admins with the Moderation right only; the images are private (loaded with the admin token).
 */
@Component({
  selector: 'app-identity-documents-modal',
  templateUrl: './identity-documents-modal.component.html',
  styleUrls: ['./identity-documents-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [CommonModule, IonButton, IonButtons, IonContent, IonHeader, IonSpinner, IonTitle, IonToolbar,
    PrivateThumbComponent, ImageViewerComponent]
})
export class IdentityDocumentsModalComponent implements OnInit {
  @Input({required: true}) workerId!: string;
  @Input() name = '';

  sets: IdentityDocumentSet[] | null = null;
  errorKey: string | null = null;
  viewerUrls: string[] | null = null;
  viewerIndex = 0;
  viewerCaptions: string[] = [];
  readonly adminDateTime = ADMIN_DATE_TIME;
  readonly captions = ['age_cert_document', 'age_cert_document_back', 'age_cert_selfie'];

  constructor(private adminService: AdminService, private modalController: ModalController,
              private cdr: ChangeDetectorRef, protected languageService: LanguageManagerService) {}

  async ngOnInit() {
    try {
      this.sets = await firstValueFrom(this.adminService.identityDocuments(this.workerId));
    } catch (err) {
      console.warn('Could not load the identity documents', err);
      this.errorKey = 'admin_request_error';
    }
    this.cdr.markForCheck();
  }

  images(set: IdentityDocumentSet): string[] {
    return [set.frontUrl, set.backUrl, set.selfieUrl];
  }

  open(set: IdentityDocumentSet, index: number) {
    this.viewerCaptions = this.captions.map(key => this.languageService.msg(key));
    this.viewerIndex = index;
    this.viewerUrls = this.images(set);
  }

  close() {
    this.modalController.dismiss();
  }
}
