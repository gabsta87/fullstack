import {AdminConversationService} from '../../services/admin-conversation.service';
import {Component, ViewChild, ChangeDetectionStrategy} from '@angular/core';
import {Router, RouterLink} from "@angular/router";
import {AuthService} from "../../services/auth.service";
import {CommonModule} from "@angular/common";
import {
  ModalController,
  IonButton,
  IonButtons,
  IonContent,
  IonHeader,
  IonIcon,
  IonItem,
  IonLabel,
  IonList,
  IonPopover,
  IonText,
  IonToolbar,
} from '@ionic/angular';
import {AuthModalComponent} from "../auth-modal/auth-modal.component";
import {firstValueFrom} from "rxjs";
import {addIcons} from "ionicons";
import {
  buildOutline,
  logInOutline,
  logOutOutline,
  personCircleOutline,
  mailOutline,
  personAddOutline
} from "ionicons/icons";
import {LanguageManagerService} from "../../services/language-manager.service";
import {SupportService} from "../../services/support.service";
import {AdminService} from "../../services/admin-service";
import {PendingCounts} from "../../models/support.model";

@Component({
    selector: 'app-header',
    imports: [CommonModule, IonButton, IonButtons, IonContent, IonHeader, IonIcon, IonItem, IonLabel, IonList, IonPopover, IonText, IonToolbar, RouterLink],
    templateUrl: './header.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./header.component.scss']
})
export class HeaderComponent {

  @ViewChild('langPopover') langPopover!: IonPopover;

  /** Admin replies the user has not read yet. */
  readonly unreadSupport$;
  /** What the admins still have to handle. */
  readonly pendingCounts$;
  /** Admins: private conversations with an unread message (badge on the account button). */
  readonly unreadAdminConversations$;

  constructor(
    public authService: AuthService,
    private router: Router,
    private modalCtrl: ModalController,
    public langService: LanguageManagerService,
    supportService: SupportService,
    adminService: AdminService,
    adminConversationService: AdminConversationService,
  ) {
    this.unreadAdminConversations$ = adminConversationService.unreadCount$;
    this.unreadSupport$ = supportService.unreadCount$;
    this.pendingCounts$ = adminService.pendingCounts$;
    addIcons({
      personCircleOutline, logOutOutline, logInOutline, buildOutline, mailOutline, personAddOutline
    });
  }

  async openAuth(mode: 'login' | 'register') {
    const modal = await this.modalCtrl.create({
      component: AuthModalComponent,
      componentProps: { mode }
    });
    await modal.present();
  }

  onLogout() {
    this.authService.logout().subscribe(() => {
      this.router.navigate(['/']);
    });
  }

  /** Visitors and advertisers write to the admins; admins answer from the dashboard. */
  get canContactSupport(): boolean {
    return SupportService.canWrite(this.authService.getUser()?.role);
  }

  /** e.g. "To handle: 2 Messages · 1 Certifications · 0 Reports" (labels of the dashboard tabs), minors when any. */
  pendingTooltip(p: PendingCounts, t: any): string {
    return `${t.admin?.support?.pending_title}: ${p.messages} ${t.admin?.tabs?.messages} · `
      + `${p.certifications + (p.ageCertifications ?? 0)} ${t.admin?.tabs?.certifications} · ${p.reports + (p.comments ?? 0)} ${t.admin?.tabs?.reports}`
      + (p.minors ? ` · ${p.minors} ${t.admin?.minors_label}` : '');
  }

  async openAdmin() {
    await this.router.navigate(['/admin-dashboard']);
  }

  async openAccount() {
    const isAuthenticated = await firstValueFrom(this.authService.isAuthenticated$);

    if (!isAuthenticated) {
      await this.openAuth('login');
      return;
    }

    // The admins' dashboard has its own button: "Account" leads them to their messages, email and password
    await this.router.navigate([this.authService.isAdmin ? '/admin-account' : '/account-router']);
  }

  changeLanguage(langCode: string) {
    this.langService.changeLanguageTo(langCode);
    this.langPopover.dismiss();
  }

  async openLangPopover(event: Event) {
    this.langPopover.event = event;
    await this.langPopover.present();
  }
}
