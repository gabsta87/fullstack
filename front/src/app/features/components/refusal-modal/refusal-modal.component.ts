import {ChangeDetectionStrategy, Component, Input} from '@angular/core';
import {IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonTitle, IonToolbar, ModalController} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {closeCircleOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {RefusalReasonsComponent} from '../refusal-reasons/refusal-reasons.component';

/**
 * Small modal to refuse a request without opening its review: the same ready-made reasons as the review
 * modal, plus a free text. Dismissed with the reason (role "refuse"), or nothing (cancelled).
 */
@Component({
  selector: 'app-refusal-modal',
  templateUrl: './refusal-modal.component.html',
  styleUrls: ['./refusal-modal.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [IonHeader, IonToolbar, IonTitle, IonButtons, IonButton, IonContent, IonIcon, RefusalReasonsComponent],
})
export class RefusalModalComponent {
  @Input() title = '';
  @Input() reasons: string[] = [];
  reason = '';

  constructor(private modalController: ModalController, protected languageService: LanguageManagerService) {
    addIcons({closeCircleOutline});
  }

  cancel() {
    this.modalController.dismiss(null, 'cancel');
  }

  refuse() {
    const reason = this.reason.trim();
    if (reason) this.modalController.dismiss(reason, 'refuse');
  }
}
