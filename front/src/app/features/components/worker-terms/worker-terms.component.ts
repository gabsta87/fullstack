import {ChangeDetectionStrategy, Component, Input} from '@angular/core';
import {IonButton, IonContent, ModalController} from '@ionic/angular';
import {LanguageManagerService} from '../../services/language-manager.service';
import {LegalText} from '../../services/common-service';
import {WorkerTermsService} from '../../services/worker-terms.service';

/**
 * Worker terms shown to an advertiser: accepting saves the exact text shown (language and version);
 * "Later" closes the modal, and the profile stays hidden until the terms are accepted.
 */
@Component({
  selector: 'app-worker-terms',
  templateUrl: './worker-terms.component.html',
  styleUrls: ['../adult-notice/adult-notice.component.scss', './worker-terms.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [IonContent, IonButton]
})
export class WorkerTermsComponent {
  @Input({ required: true }) text!: LegalText;
  /** Terms already accepted, re-read from profile management: nothing to accept, a close button only. */
  @Input() readOnly = false;

  /** A new version: the profile stays public until this date (null when already hidden). */
  get deadline(): string | null {
    return this.workerTerms.deadline;
  }

  /** Code of the language being loaded (its flag is dimmed meanwhile). */
  loading: string | null = null;
  saving = false;
  /** `messages.*` key of the last problem, shown above the buttons. */
  errorKey: string | null = null;

  constructor(private modalCtrl: ModalController,
              protected languageService: LanguageManagerService,
              private workerTerms: WorkerTermsService) {}

  /** A flag switches the site language and shows the terms in it (acceptance is saved for the text shown). */
  selectLanguage(code: string) {
    if (this.loading || this.saving || code === this.languageService.currentCode) return;
    this.loading = code;
    this.languageService.changeLanguageTo(code);
    this.reload(code);
  }

  accept() {
    if (this.saving) return;
    this.saving = true;
    this.errorKey = null;
    this.workerTerms.accept(this.text).subscribe({
      next: () => {
        this.saving = false;
        this.modalCtrl.dismiss(true);
      },
      error: err => {
        this.saving = false;
        if (err?.status === 409 || err?.status === 404) {
          // The admins published a new version meanwhile: show it before it is accepted
          this.errorKey = 'terms_outdated';
          this.reload(this.languageService.currentCode);
        } else {
          console.warn('Could not save the acceptance of the worker terms', err);
          this.errorKey = 'terms_error';
        }
      },
    });
  }

  later() {
    this.modalCtrl.dismiss(false);
  }

  private reload(code: string) {
    this.workerTerms.load(code).subscribe({
      next: text => {
        this.text = text;
        this.loading = null;
      },
      error: err => {
        console.warn('Could not load the worker terms in this language', err);
        this.loading = null;
      },
    });
  }
}
