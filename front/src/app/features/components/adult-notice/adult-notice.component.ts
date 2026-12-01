import {ChangeDetectionStrategy, Component, Input} from '@angular/core';
import {IonButton, IonContent, ModalController} from "@ionic/angular/standalone";
import {LanguageManagerService} from "../../services/language-manager.service";
import {CommonService, LegalText} from "../../services/common-service";
import {saveAcceptedNotice} from "../../utils/adult-notice";

/** Where visitors who decline are sent. */
export const LEAVE_URL = 'https://www.google.com';

/** First-visit notice: the site is reserved for adults. The visitor accepts or leaves. */
@Component({
  selector: 'app-adult-notice',
  templateUrl: './adult-notice.component.html',
  styleUrls: ['./adult-notice.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [IonContent, IonButton]
})
export class AdultNoticeComponent {
  @Input({ required: true }) text!: LegalText;

  /** Code of the language being loaded (its flag is dimmed meanwhile). */
  loading: string | null = null;

  constructor(private modalCtrl: ModalController,
              protected languageService: LanguageManagerService,
              private commonService: CommonService) {}

  /** A flag switches the site language and shows the notice in it (acceptance is saved for the text shown). */
  selectLanguage(code: string) {
    if (this.loading || code === this.languageService.currentCode) return;
    this.loading = code;
    this.languageService.changeLanguageTo(code);
    this.commonService.getLegalText('ADULT_NOTICE', code.toLowerCase()).subscribe({
      next: text => {
        this.text = text;
        this.loading = null;
      },
      error: err => {
        console.warn('Could not load the adult notice in this language', err);
        this.loading = null;
      },
    });
  }

  accept() {
    saveAcceptedNotice(this.text);
    this.modalCtrl.dismiss(true);
  }

  leave() {
    window.location.href = LEAVE_URL;
  }
}
