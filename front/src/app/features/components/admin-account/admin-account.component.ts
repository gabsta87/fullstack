import {ChangeDetectionStrategy, Component, inject} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {ActivatedRoute, Router} from '@angular/router';
import {IonCard, IonCardContent, IonContent, IonLabel, IonSegment, IonSegmentButton, IonToolbar} from '@ionic/angular';
import {HeaderComponent} from '../header/header.component';
import {AccountSettingsComponent} from '../account-settings/account-settings.component';
import {AdminConversationsComponent} from '../admin-conversations/admin-conversations.component';
import {AuthService} from '../../services/auth.service';
import {AdminConversationService} from '../../services/admin-conversation.service';
import {LanguageManagerService} from '../../services/language-manager.service';

type AdminAccountTab = 'messages' | 'account';

/**
 * Account page of an admin: private messages with the other admins, and the email and password
 * (changed like any other account, current password required). The tab is kept in the address (?tab=).
 */
@Component({
  selector: 'app-admin-account',
  imports: [CommonModule, FormsModule, IonContent, IonCard, IonCardContent, IonToolbar, IonSegment, IonSegmentButton,
    IonLabel, HeaderComponent, AccountSettingsComponent, AdminConversationsComponent],
  templateUrl: './admin-account.component.html',
  styleUrls: ['./admin-account.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminAccountComponent {
  protected readonly languageService = inject(LanguageManagerService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  readonly email = inject(AuthService).getUser()?.email ?? '';
  readonly unread$ = inject(AdminConversationService).unreadCount$;
  /** ?to=<admin id>: the Team tab's message button opens the form addressed to that admin. */
  readonly recipientId = this.route.snapshot.queryParamMap.get('to');

  private tab: AdminAccountTab = this.route.snapshot.queryParamMap.get('tab') === 'account' ? 'account' : 'messages';

  get activeTab(): AdminAccountTab {
    return this.tab;
  }

  set activeTab(tab: AdminAccountTab) {
    this.tab = tab;
    this.router.navigate([], {queryParams: {tab, to: null}, queryParamsHandling: 'merge', replaceUrl: true});
  }
}
