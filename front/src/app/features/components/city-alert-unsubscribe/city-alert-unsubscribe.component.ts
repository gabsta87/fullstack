import {ChangeDetectionStrategy, Component, OnInit} from '@angular/core';
import {AsyncPipe} from '@angular/common';
import {ActivatedRoute, Router} from '@angular/router';
import {HttpClient} from '@angular/common/http';
import {firstValueFrom} from 'rxjs';
import {IonButton, IonContent, IonSpinner} from '@ionic/angular';
import {environment} from '../../../../environments/environment';
import {LanguageManagerService} from '../../services/language-manager.service';

/**
 * Link of the city alert emails: stops the alert without logging in. A button confirms first, so that mail
 * scanners opening the link do not unsubscribe anyone.
 */
@Component({
  selector: 'app-city-alert-unsubscribe',
  templateUrl: './city-alert-unsubscribe.component.html',
  styleUrls: ['./city-alert-unsubscribe.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
  imports: [AsyncPipe, IonContent, IonButton, IonSpinner]
})
export class CityAlertUnsubscribeComponent implements OnInit {
  token: string | null = null;
  state: 'ask' | 'sending' | 'done' | 'error' = 'ask';

  constructor(private route: ActivatedRoute, private router: Router, private http: HttpClient,
              protected languageService: LanguageManagerService) {}

  ngOnInit(): void {
    this.token = this.route.snapshot.queryParamMap.get('token');
  }

  async confirm(): Promise<void> {
    if (!this.token) return;
    this.state = 'sending';
    try {
      await firstValueFrom(this.http.post(`${environment.apiBase}/auth/city-alert/unsubscribe`, { token: this.token }));
      this.state = 'done';
    } catch (err) {
      console.warn('City alert unsubscribe failed', err);
      this.state = 'error';
    }
  }

  goHome(): void {
    void this.router.navigate(['/']);
  }
}
