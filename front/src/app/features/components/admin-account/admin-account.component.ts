import {ChangeDetectionStrategy, Component, inject} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {ActivatedRoute, Router} from '@angular/router';
import {IonCard, IonCardContent, IonContent, IonIcon, IonLabel, IonSegment, IonSegmentButton, IonToolbar} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {warningOutline} from 'ionicons/icons';
import {HeaderComponent} from '../header/header.component';
import {AccountSettingsComponent} from '../account-settings/account-settings.component';
import {AdminConversationsComponent} from '../admin-conversations/admin-conversations.component';
import {AuthService} from '../../services/auth.service';
import {AdminConversationService} from '../../services/admin-conversation.service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {isPseudonym} from '../../utils/pseudonym';

type AdminAccountTab = 'messages' | 'account';

/**
 * Account page of an admin: private messages with the other admins, and the pseudonym, email and password
 * (changed like any other account, current password required). The tab is kept in the address (?tab=).
 * Without a pseudonym only the account tab is open: the pseudonym signs their messages to the users.
 */
@Component({
  selector: 'app-admin-account',
  imports: [CommonModule, FormsModule, IonContent, IonCard, IonCardContent, IonIcon, IonToolbar, IonSegment, IonSegmentButton,
    IonLabel, HeaderComponent, AccountSettingsComponent, AdminConversationsComponent],
  templateUrl: './admin-account.component.html',
  styleUrls: ['./admin-account.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminAccountComponent {
  protected readonly languageService = inject(LanguageManagerService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly authService = inject(AuthService);
  readonly email = this.authService.getUser()?.email ?? '';
  /** The current pseudonym; empty while the name is still the address an invited admin started with. */
  readonly pseudonym = isPseudonym(this.authService.getUser()?.username) ? this.authService.getUser()!.username! : '';
  readonly unread$ = inject(AdminConversationService).unreadCount$;
  /** ?to=<admin id>: the Team tab's message button opens the chat with that admin. */
  readonly recipientId = this.route.snapshot.queryParamMap.get('to');

  private tab: AdminAccountTab = this.route.snapshot.queryParamMap.get('tab') === 'account' ? 'account' : 'messages';

  constructor() {
    addIcons({warningOutline});
  }

  /** No pseudonym yet: only the account tab (the server refuses the admin area too). */
  get locked(): boolean {
    return !!this.authService.getUser()?.pseudonymMissing;
  }

  get activeTab(): AdminAccountTab {
    return this.locked ? 'account' : this.tab;
  }

  set activeTab(tab: AdminAccountTab) {
    this.tab = tab;
    this.router.navigate([], {queryParams: {tab, to: null}, queryParamsHandling: 'merge', replaceUrl: true});
  }

  /** The server accepted the pseudonym: reload the account, which opens the admin area (stream, badges). */
  pseudonymSaved(): void {
    this.authService.reloadAccount();
  }
}
