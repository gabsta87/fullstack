import {ChangeDetectionStrategy, Component, DestroyRef, ElementRef, inject, Input, OnInit, ViewChild} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {chatbubblesOutline, chevronBackOutline, sendOutline} from 'ionicons/icons';
import {forkJoin} from 'rxjs';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminConversationService} from '../../services/admin-conversation.service';
import {AdminService} from '../../services/admin-service';
import {AuthService} from '../../services/auth.service';
import {AdminConversation} from '../../models/admin-conversation.model';
import {TeamAdmin} from '../../models/user.model';
import {InputLimits} from '../../utils/input-limits';
import {canSend, supportErrorKey} from '../../utils/support';
import {isPseudonym} from '../../utils/pseudonym';

/** One line of the left column: an admin one talks with (or is about to). */
interface Chat {
  /** The other admin; null once their account is deleted (read-only). */
  otherId: string | null;
  name: string;
  /** Their address, shown smaller under the name (null once deleted). */
  email: string | null;
  /** The shared thread; null before the first message. */
  conversationId: number | null;
  otherDeleted: boolean;
  unread: boolean;
  lastMessageAt: string | null;
}

/**
 * Messages tab of the admin account page, like a chat app: on the left the admins one talks with (latest message
 * first), on the right the thread with the selected one. Two admins share one thread (only they read it).
 * "New chat" picks any other admin. ?to=<admin id> opens the chat with that admin (Team tab's message button),
 * otherwise the latest chat is open on wide screens.
 */
@Component({
  selector: 'app-admin-conversations',
  imports: [CommonModule, FormsModule, IonIcon, IonButton, IonSpinner],
  templateUrl: './admin-conversations.component.html',
  styleUrls: ['../support/support.component.scss', './admin-conversations.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminConversationsComponent implements OnInit {

  /** Opens the chat with this admin (Team tab's message button). */
  @Input() recipientId: string | null = null;

  @ViewChild('thread') thread?: ElementRef<HTMLElement>;

  readonly limits = InputLimits;
  readonly canSend = canSend;

  conversations: AdminConversation[] | null = null;
  /** Every other admin not banned: one can start a chat with them. */
  admins: TeamAdmin[] = [];

  /** The open chat, and its messages once loaded (null before the first message). */
  current: Chat | null = null;
  detail: AdminConversation | null = null;

  /** Value of the "new chat" select (reset after each choice). */
  newWith = '';
  message = '';
  sending = false;
  /** Key of the "support" translation section, shown under the form that failed. */
  errorKey: string | null = null;

  private readonly destroyRef = inject(DestroyRef);

  constructor(public languageService: LanguageManagerService,
              private conversationService: AdminConversationService,
              private adminService: AdminService,
              private authService: AuthService) {
    addIcons({chatbubblesOutline, chevronBackOutline, sendOutline});
  }

  ngOnInit(): void {
    const me = this.authService.getUser()?.id;
    forkJoin({list: this.conversationService.mine(), admins: this.adminService.getAdmins()}).subscribe({
      next: ({list, admins}) => {
        this.conversations = list;
        this.admins = admins.filter(a => a.id !== me && !a.banned);
        if (this.recipientId) this.chatWith(this.recipientId);
        // Wide screens: the latest chat opens by itself (on phones the list comes first)
        if (!this.current && this.chats.length && window.matchMedia('(min-width: 768px)').matches) {
          this.open(this.chats[0]);
        }
      },
      error: err => {
        console.error('Could not load the admin conversations', err);
        this.conversations = this.conversations ?? [];
      },
    });
    this.conversationService.changed$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(id => {
      this.load();
      if (this.current?.conversationId === id || (this.current && this.current.conversationId === null)) {
        this.reloadCurrent();
      }
    });
  }

  /** The left column: one line per admin, the latest message first. */
  get chats(): Chat[] {
    const lines: Chat[] = (this.conversations ?? []).map(c => ({
      otherId: c.otherId, name: c.otherName, email: c.otherEmail, conversationId: c.id, otherDeleted: c.otherDeleted,
      unread: c.unread, lastMessageAt: c.lastMessageAt,
    }));
    // A chat opened from "new chat" or the Team tab, before its first message: on top
    if (this.current && this.current.conversationId === null && !lines.some(l => l.otherId === this.current!.otherId)) {
      lines.unshift(this.current);
    }
    return lines;
  }

  /** Admins one has no chat with yet (the "new chat" select). */
  get newChatAdmins(): TeamAdmin[] {
    const talking = new Set((this.conversations ?? []).map(c => c.otherId));
    return this.admins.filter(a => !talking.has(a.id));
  }

  load(): void {
    this.conversationService.mine().subscribe({
      next: list => this.conversations = list,
      error: err => console.warn('Could not reload the admin conversations', err),
    });
  }

  /** Opens the chat with this admin: their thread if there is one, otherwise an empty chat. */
  chatWith(adminId: string): void {
    const existing = (this.conversations ?? []).find(c => c.otherId === adminId);
    if (existing) {
      this.open(this.chats.find(l => l.conversationId === existing.id)!);
      return;
    }
    const admin = this.admins.find(a => a.id === adminId);
    if (!admin) return;
    this.open({otherId: admin.id, name: adminName(admin), email: admin.email, conversationId: null, otherDeleted: false,
      unread: false, lastMessageAt: null});
  }

  /** "New chat" select: opens it and resets the select. */
  pickNew(adminId: string): void {
    if (adminId) this.chatWith(adminId);
    setTimeout(() => this.newWith = '');
  }

  open(chat: Chat): void {
    this.current = chat;
    this.detail = null;
    this.errorKey = null;
    this.reloadCurrent();
  }

  backToList(): void {
    this.current = null;
    this.detail = null;
    this.errorKey = null;
  }

  isOpen(chat: Chat): boolean {
    return !!this.current && (chat.conversationId !== null
      ? this.current.conversationId === chat.conversationId
      : this.current.otherId === chat.otherId);
  }

  /** Writes to the open chat: the server adds to the shared thread (or starts it). */
  send(): void {
    const chat = this.current;
    if (!chat?.otherId || chat.otherDeleted || this.sending || !canSend(this.message, InputLimits.SUPPORT_MESSAGE_MAX)) return;
    this.sending = true;
    this.errorKey = null;
    this.conversationService.start(chat.otherId, '', this.message.trim()).subscribe({
      next: c => {
        this.sending = false;
        this.message = '';
        this.detail = c;
        this.current = {...chat, conversationId: c.id, unread: false, lastMessageAt: c.lastMessageAt};
        this.conversations = [{...c, messages: null},
          ...(this.conversations ?? []).filter(x => x.otherId !== c.otherId)];
        this.scrollToEnd();
      },
      error: (err: HttpErrorResponse) => {
        this.sending = false;
        this.errorKey = supportErrorKey(err.status, 'reply');
      },
    });
  }

  /** Ctrl/Cmd + Enter sends, Enter alone makes a new line. */
  onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      this.send();
    }
  }

  readonly adminName = adminName;

  /** False for an admin who has not chosen a pseudonym yet: "no pseudonym yet" stands for the name. */
  hasPseudonym(chat: Chat): boolean {
    return isPseudonym(chat.name) || !chat.email;
  }

  private reloadCurrent(): void {
    const id = this.current?.conversationId;
    if (id == null) {
      // An empty chat: its thread may have been started by the other admin meanwhile
      const started = (this.conversations ?? []).find(c => c.otherId === this.current?.otherId);
      if (started && this.current) this.current = {...this.current, conversationId: started.id};
      else return;
    }
    const conversationId = this.current!.conversationId!;
    this.conversationService.one(conversationId).subscribe({
      next: c => {
        if (this.current?.conversationId !== conversationId) return;
        this.detail = c;
        this.scrollToEnd();
        if (c.unread) {
          this.conversationService.markRead(conversationId).subscribe({
            next: () => this.markReadLocally(conversationId),
            error: err => console.warn('Could not mark the conversation as read', err),
          });
        }
      },
      error: err => console.error('Could not open the conversation', err),
    });
  }

  private markReadLocally(id: number): void {
    if (this.detail?.id === id) this.detail = {...this.detail, unread: false};
    this.conversations = (this.conversations ?? []).map(c => c.id === id ? {...c, unread: false} : c);
  }

  private scrollToEnd(): void {
    setTimeout(() => {
      const el = this.thread?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}

/** The pseudonym; the address only for an admin who has not chosen one yet. */
function adminName(a: TeamAdmin): string {
  return isPseudonym(a.username) ? a.username : a.email;
}
