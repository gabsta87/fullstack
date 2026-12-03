import {Component, Input, OnInit, ChangeDetectionStrategy} from '@angular/core';
import {ModalController} from "@ionic/angular";
import {addIcons} from "ionicons";
import {alertCircleOutline, cloudUploadOutline, sendOutline, refreshOutline} from "ionicons/icons";
import {CommonModule} from "@angular/common";
import {LanguageManagerService} from "../../services/language-manager.service";
import {isFileDrag} from "../../utils/file-drag";
import {
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonTitle,
  IonToolbar,
} from '@ionic/angular';

@Component({
    selector: 'app-certification-modal',
    templateUrl: './certification-modal.component.html',
    styleUrls: ['./certification-modal.component.scss'],
    changeDetection: ChangeDetectionStrategy.Eager,
    imports: [IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonTitle, IonToolbar, CommonModule]
})
export class CertificationModalComponent implements OnInit {
  @Input() verificationCode!: string;
  @Input() adminMessage?: string;
  @Input() existingPhotoUrl?: string; // Optional: the user may already have submitted a photo

  selectedFile: File | null = null;
  previewUrl: string | null = null;

  constructor(
    private modalController: ModalController,
    protected languageService: LanguageManagerService
  ) {
    addIcons({
      alertCircleOutline, cloudUploadOutline, sendOutline, refreshOutline
    });
  }

  ngOnInit() {
    // Show the existing photo in the preview
    if (this.existingPhotoUrl) {
      this.previewUrl = this.existingPhotoUrl;
    }
  }

  dismiss() {
    this.modalController.dismiss();
  }

  onFileSelected(event: any) {
    const file = event.target.files[0];
    if (file) this.useFile(file);
    event.target.value = '';
  }

  // Photo dragged from the computer onto the upload area (the page under the modal ignores it)
  isDragOver = false;

  onDragOver(event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    event.stopPropagation();
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy';
    this.isDragOver = true;
  }

  onDragLeave(event: DragEvent) {
    const next = event.relatedTarget as Node | null;
    if (next && (event.currentTarget as Node).contains(next)) return; // still inside the area
    this.isDragOver = false;
  }

  onDrop(event: DragEvent) {
    if (!isFileDrag(event)) return;
    event.preventDefault();
    event.stopPropagation();
    this.isDragOver = false;
    const image = Array.from(event.dataTransfer?.files ?? []).find(f => f.type.startsWith('image/'));
    this.wrongFile = !image;
    if (image) this.useFile(image);
  }

  /** True after dropping something that is not an image. */
  wrongFile = false;

  private useFile(file: File) {
    this.wrongFile = false;
    this.selectedFile = file;
    // Temporary URL to preview the new photo right away
    if (this.previewUrl?.startsWith('blob:')) URL.revokeObjectURL(this.previewUrl);
    this.previewUrl = URL.createObjectURL(file);
  }

  submitCertificationPhoto() {
    if (!this.selectedFile && !this.existingPhotoUrl) return;

    this.modalController.dismiss({
      file: this.selectedFile
    }, 'submitted');
  }
}
