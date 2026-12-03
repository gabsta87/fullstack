import {ChangeDetectionStrategy, Component, inject} from '@angular/core';
import {CommonModule} from '@angular/common';
import {IonCard, IonCardContent, IonContent} from '@ionic/angular';
import {HeaderComponent} from '../header/header.component';
import {AccountSettingsComponent} from '../account-settings/account-settings.component';
import {AuthService} from '../../services/auth.service';
import {LanguageManagerService} from '../../services/language-manager.service';

/** Account page of an admin: email and password, changed like any other account (current password required). */
@Component({
  selector: 'app-admin-account',
  imports: [CommonModule, IonContent, IonCard, IonCardContent, HeaderComponent, AccountSettingsComponent],
  templateUrl: './admin-account.component.html',
  styleUrls: ['./admin-account.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminAccountComponent {
  protected readonly languageService = inject(LanguageManagerService);
  readonly email = inject(AuthService).getUser()?.email ?? '';
}
