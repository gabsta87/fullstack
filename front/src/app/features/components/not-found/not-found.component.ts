import {ChangeDetectionStrategy, Component} from '@angular/core';
import {ActivatedRoute, Router} from '@angular/router';
import {IonButton, IonContent, IonIcon} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {alertCircleOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {HeaderComponent} from '../header/header.component';

/**
 * Error page: a profile that is not public (hidden, banned, locked, incomplete...) or a page that does not exist.
 * Says so instead of a silent jump to the gallery; never tells why a profile is not public.
 */
@Component({
  selector: 'app-not-found',
  templateUrl: './not-found.component.html',
  styleUrls: ['./not-found.component.scss'],
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [HeaderComponent, IonContent, IonButton, IonIcon]
})
export class NotFoundComponent {
  /** 'profile': the profile is not public; otherwise an unknown page. */
  readonly what: 'profile' | 'page';

  constructor(route: ActivatedRoute, private router: Router, protected languageService: LanguageManagerService) {
    addIcons({alertCircleOutline});
    this.what = route.snapshot.queryParamMap.get('what') === 'profile' ? 'profile' : 'page';
  }

  goHome(): void {
    this.router.navigate(['/']);
  }
}
