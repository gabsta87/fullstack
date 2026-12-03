import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {ModalController} from '@ionic/angular';
import {firstValueFrom, Observable} from 'rxjs';
import {tap} from 'rxjs/operators';
import {environment} from '../../../environments/environment';
import {AuthService} from './auth.service';
import {CommonService, LegalText} from './common-service';
import {LanguageManagerService} from './language-manager.service';
import {UserRole} from '../models/roles';
import {WorkerTermsComponent} from '../components/worker-terms/worker-terms.component';

/** Key of the worker terms among the legal texts. */
export const WORKER_TERMS = 'WORKER_TERMS';

/** Last acceptance of the worker terms (`POST /account/worker/terms`). */
export interface WorkerTermsStatus {
  accepted: boolean;
  language: string | null;
  version: number | null;
  acceptedAt: string | null;
}

/**
 * Blocking worker terms: an advertiser's profile is public only once the current version is accepted.
 * The terms are shown at login while they are pending, and again from profile management.
 */
@Injectable({ providedIn: 'root' })
export class WorkerTermsService {
  private open = false;

  constructor(private http: HttpClient,
              private auth: AuthService,
              private commonService: CommonService,
              private languageService: LanguageManagerService,
              private modalCtrl: ModalController) {}

  /** The signed-in advertiser still has to accept the current terms (their profile is hidden, or soon: see deadline). */
  get pending(): boolean {
    const user = this.auth.getUser();
    return user?.role === UserRole.WORKER && !!user.termsPending;
  }

  /** A new version is pending but the profile stays public until this date (dd.MM.yyyy); null if already hidden. */
  get deadline(): string | null {
    const deadline = this.pending ? this.auth.getUser()?.termsDeadline : null;
    if (!deadline) return null;
    const d = new Date(deadline);
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()}`;
  }

  /** Current terms in a site language (the backend falls back to English). */
  load(lang: string = this.languageService.currentCode): Observable<LegalText> {
    return this.commonService.getLegalText(WORKER_TERMS, lang.toLowerCase());
  }

  /** Accepts exactly the text shown (409 if a newer version was published meanwhile). */
  accept(text: LegalText): Observable<WorkerTermsStatus> {
    return this.http.post<WorkerTermsStatus>(`${environment.apiBase}/account/worker/terms`,
      { language: text.language, version: text.version })
      .pipe(tap(status => this.auth.setTermsPending(!status.accepted)));
  }

  /** Shows the terms if the advertiser has not accepted them yet. */
  async showIfPending(): Promise<void> {
    if (this.pending) await this.show();
  }

  /**
   * Shows the terms (once at a time); resolves when the modal is closed.
   * readOnly: the advertiser re-reads the terms already accepted (a close button only).
   */
  async show(readOnly = false): Promise<void> {
    if (this.open) return;
    this.open = true;
    try {
      const text = await firstValueFrom(this.load());
      const modal = await this.modalCtrl.create({
        component: WorkerTermsComponent,
        componentProps: { text, readOnly },
        backdropDismiss: readOnly,
        cssClass: ['adult-notice-modal', 'worker-terms-modal'],
      });
      await modal.present();
      await modal.onDidDismiss();
    } catch (err) {
      console.warn('Could not load the worker terms', err);
    } finally {
      this.open = false;
    }
  }
}
