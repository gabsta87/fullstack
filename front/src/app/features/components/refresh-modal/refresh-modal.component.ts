import {ChangeDetectionStrategy, Component, Input} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonInput, IonItem, IonTitle, IonToolbar, ModalController} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {arrowUpCircleOutline, closeOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {InputLimits} from '../../utils/input-limits';
import {appendEmoji, SHORT_MESSAGE_EMOJIS} from '../../utils/short-message';

/**
 * Refresh window: the short message of the gallery card (with quick emojis) is set right before moving back up.
 * Dismissed with { shortDescription } to refresh, nothing to cancel.
 */
@Component({
  selector: 'app-refresh-modal',
  templateUrl: './refresh-modal.component.html',
  styleUrls: ['./refresh-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [CommonModule, FormsModule, IonHeader, IonToolbar, IonTitle, IonButtons, IonButton, IonIcon, IonContent, IonItem, IonInput]
})
export class RefreshModalComponent {
  /** Current message of the card. */
  @Input() message = '';
  /** e.g. "3/4": refreshes left today. */
  @Input() left = '';

  readonly emojis = SHORT_MESSAGE_EMOJIS;
  readonly max = InputLimits.SHORT_DESCRIPTION_MAX;

  constructor(private modalCtrl: ModalController, protected languageService: LanguageManagerService) {
    addIcons({ arrowUpCircleOutline, closeOutline });
  }

  /** False when the emoji would not fit any more. */
  canAdd(emoji: string): boolean {
    return appendEmoji(this.message, emoji, this.max) !== (this.message ?? '');
  }

  add(emoji: string): void {
    this.message = appendEmoji(this.message, emoji, this.max);
  }

  cancel(): void {
    void this.modalCtrl.dismiss();
  }

  confirm(): void {
    void this.modalCtrl.dismiss({ shortDescription: (this.message ?? '').trim() });
  }
}
