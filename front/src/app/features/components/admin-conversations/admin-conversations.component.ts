import {ChangeDetectionStrategy, Component, DestroyRef, ElementRef, inject, Input, OnInit, ViewChild} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {addOutline, chatbubblesOutline, chevronBackOutline, sendOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminConversationService} from '../../services/admin-conversation.service';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {AdminConversation} from '../../models/admin-conversation.model';
import {TeamAdmin} from '../../models/user.model';
import {InputLimits} from '../../utils/input-limits';
import {canSend, supportErrorKey} from '../../utils/support';

/**
 * Messages tab of the admin account page: private conversations with another admin (only the two of them read
 * them). Same layout as the visitors' messages: list and open conversation side by side on wide screens.
 */
@Component({
  selector: 'app-admin-conversations',
  imports: [CommonModule, FormsModule, IonIcon, IonButton, IonSpinner],
  templateUrl: './admin-conversations.component.html',
  styleUrls: ['../support/support.component.scss', './admin-conversations.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminConversationsComponent implements OnInit {

  /** Opens the form addressed to this admin (Team tab's message button). */
  @Input() recipientId: string | null = null;

  @ViewChild('thread') thread?: ElementRef<HTMLElement>;

  readonly limits = InputLimits;
  readonly canSend = canSend;

  conversations: AdminConversation[] | null = null;
  selected: AdminConversation | null = null;
  composing = false;
  /** Admins one can write to: every other admin not banned. */
  admins: TeamAdmin[] = [];

  to = '';
  subject = '';
  message = '';
  reply = '';
  sending = false;
  /** Key of the "support" translation section, shown under the form that failed. */
  errorKey: string | null = null;

  private readonly destroyRef = inject(DestroyRef);

  constructor(public languageService: LanguageManagerService,
              private conversationService: AdminConversationService,
              private adminService: AdminService,
              private authService: AuthService) {
    addIcons({addOutline, chatbubblesOutline, chevronBackOutline, sendOutline});
  }

  ngOnInit(): void {
    this.load();
    const me = this.authService.getUser()?.id;
    this.adminService.getAdmins().subscribe({
      next: admins => {
        this.admins = admins.filter(a => a.id !== me && !a.banned);
        if (this.recipientId && this.admins.some(a => a.id === this.recipientId)) {
          this.startNew();
          this.to = this.recipientId;
        }
      },
      error: err => console.warn('Could not load the admins', err),
    });
    this.conversationService.changed$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(id => {
      this.load();
      if (this.selected?.id === id) this.open(id);
    });
  }

  load(): void {
    this.conversationService.mine().subscribe({
      next: list => this.conversations = list,
      error: err => {
        console.error('Could not load the admin conversations', err);
        this.conversations = [];
      },
    });
  }

  startNew(): void {
    this.selected = null;
    this.composing = true;
    this.errorKey = null;
  }

  open(id: number): void {
    this.composing = false;
    this.errorKey = null;
    this.conversationService.one(id).subscribe({
      next: c => {
        this.selected = c;
        this.scrollToEnd();
        if (c.unread) {
          this.conversationService.markRead(id).subscribe({
            next: () => this.markReadLocally(id),
            error: err => console.warn('Could not mark the conversation as read', err),
          });
        }
      },
      error: err => console.error('Could not open the conversation', err),
    });
  }

  backToList(): void {
    this.selected = null;
    this.composing = false;
    this.errorKey = null;
  }

  get canStart(): boolean {
    return !!this.to && canSend(this.subject, InputLimits.SUPPORT_SUBJECT_MAX)
      && canSend(this.message, InputLimits.SUPPORT_MESSAGE_MAX);
  }

  /** Name and address; the address alone when the name is the address (or missing). */
  adminLabel(a: TeamAdmin): string {
    return a.username && a.username !== a.email ? `${a.username} (${a.email})` : a.email;
  }

  sendNew(): void {
    if (this.sending || !this.canStart) return;
    this.sending = true;
    this.errorKey = null;
    this.conversationService.start(this.to, this.subject.trim(), this.message.trim()).subscribe({
      next: c => {
        this.sending = false;
        this.to = '';
        this.subject = '';
        this.message = '';
        this.composing = false;
        this.selected = c;
        this.conversations = [{...c, messages: null}, ...(this.conversations ?? [])];
        this.scrollToEnd();
      },
      error: (err: HttpErrorResponse) => {
        this.sending = false;
        this.errorKey = supportErrorKey(err.status, 'reply');
      },
    });
  }

  sendReply(): void {
    const c = this.selected;
    if (!c || c.otherDeleted || this.sending || !canSend(this.reply, InputLimits.SUPPORT_MESSAGE_MAX)) return;
    this.sending = true;
    this.errorKey = null;
    this.conversationService.reply(c.id, this.reply.trim()).subscribe({
      next: updated => {
        this.sending = false;
        this.reply = '';
        this.selected = updated;
        this.conversations = [{...updated, messages: null},
          ...(this.conversations ?? []).filter(x => x.id !== updated.id)];
        this.scrollToEnd();
      },
      error: (err: HttpErrorResponse) => {
        this.sending = false;
        this.errorKey = supportErrorKey(err.status, 'reply');
      },
    });
  }

  /** Ctrl/Cmd + Enter sends, Enter alone makes a new line. */
  onReplyKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      this.sendReply();
    }
  }

  private markReadLocally(id: number): void {
    if (this.selected?.id === id) this.selected = {...this.selected, unread: false};
    this.conversations = (this.conversations ?? []).map(c => c.id === id ? {...c, unread: false} : c);
  }

  private scrollToEnd(): void {
    setTimeout(() => {
      const el = this.thread?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
