import {ChangeDetectionStrategy, Component, DestroyRef, ElementRef, EventEmitter, inject, OnInit, Output, ViewChild} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {Router} from '@angular/router';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {HttpErrorResponse} from '@angular/common/http';
import {Subject} from 'rxjs';
import {debounceTime, distinctUntilChanged} from 'rxjs/operators';
import {IonButton, IonIcon, IonSpinner} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {
  checkmarkDoneOutline, closeCircleOutline, personOutline, refreshOutline, searchOutline, sendOutline
} from 'ionicons/icons';
import {AdminService} from '../../services/admin-service';
import {LanguageManagerService} from '../../services/language-manager.service';
import {AdminSupportTicket, AdminSupportTicketDetail, TicketFilter} from '../../models/support.model';
import {UserRole} from '../../models/roles';
import {InputLimits} from '../../utils/input-limits';
import {canSend, supportErrorKey, ticketStatusKey} from '../../utils/support';
import {isPseudonym} from '../../utils/pseudonym';
import {TeamAdmin} from '../../models/user.model';

/**
 * Admin inbox of the support messages: conversations sorted by last message (oldest first),
 * filtered by state and searched by user (name, email, id), ticket number or subject.
 */
@Component({
  selector: 'admin-support',
  imports: [CommonModule, FormsModule, IonButton, IonIcon, IonSpinner],
  templateUrl: './admin-support.component.html',
  styleUrls: ['./admin-support.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class AdminSupportComponent implements OnInit {

  /** A visitor or admin account to show in the users table (advertisers open their profile instead). */
  @Output() showUser = new EventEmitter<string>();

  @ViewChild('thread') thread?: ElementRef<HTMLElement>;

  readonly filters: TicketFilter[] = ['PENDING', 'HANDLED', 'ALL'];
  readonly limits = InputLimits;
  readonly statusKey = ticketStatusKey;
  readonly canSend = canSend;

  filter: TicketFilter = 'PENDING';
  search = '';
  /** Only the conversations where this admin wrote ('' = every conversation). */
  adminFilter = '';
  /** Every admin, for the filter above. */
  admins: TeamAdmin[] = [];
  tickets: AdminSupportTicket[] | null = null;
  detail: AdminSupportTicketDetail | null = null;
  reply = '';
  busy = false;
  errorKey: string | null = null;

  private readonly search$ = new Subject<string>();
  private readonly destroyRef = inject(DestroyRef);

  constructor(private adminService: AdminService,
              private router: Router,
              public languageService: LanguageManagerService) {
    addIcons({checkmarkDoneOutline, closeCircleOutline, personOutline, refreshOutline, searchOutline, sendOutline});
  }

  ngOnInit(): void {
    this.load();
    this.adminService.getAdmins().subscribe({
      next: admins => this.admins = [...admins].sort((a, b) => adminName(a).localeCompare(adminName(b))),
      error: err => console.warn('Could not load the admins', err),
    });
    this.search$.pipe(debounceTime(300), distinctUntilChanged(), takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.load());
    // A user wrote, or another admin replied / closed / reopened
    this.adminService.supportChanged$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(id => {
      this.load();
      if (this.detail?.ticket.id === id) this.open(id, false);
    });
  }

  load(): void {
    this.adminService.getSupportTickets(this.filter, this.search, this.adminFilter).subscribe({
      next: tickets => this.tickets = tickets,
      error: err => {
        console.error('Could not load the support inbox', err);
        this.tickets = [];
      },
    });
  }

  setFilter(filter: TicketFilter): void {
    if (this.filter === filter) return;
    this.filter = filter;
    this.tickets = null;
    this.load();
  }

  setAdminFilter(adminId: string): void {
    this.adminFilter = adminId;
    this.tickets = null;
    this.load();
  }

  readonly adminName = adminName;

  onSearch(value: string): void {
    this.search = value;
    this.search$.next(value);
  }

  clearSearch(): void {
    this.onSearch('');
  }

  /** All the tickets of one user, whatever their state: searched by their address (or name). */
  showUserTickets(user: { email: string | null; username: string | null }): void {
    const key = user.email || user.username || '';
    this.filter = 'ALL';
    this.adminFilter = '';
    this.search = key;
    this.search$.next(key);
    this.load();
  }

  open(id: number, scroll = true): void {
    this.errorKey = null;
    this.adminService.getSupportTicket(id).subscribe({
      next: detail => {
        this.detail = detail;
        if (scroll) this.scrollToEnd();
      },
      error: err => console.error('Could not open the support ticket', err),
    });
  }

  sendReply(): void {
    const id = this.detail?.ticket.id;
    if (!id || this.busy || !canSend(this.reply, InputLimits.SUPPORT_MESSAGE_MAX)) return;
    this.run(this.adminService.replyToSupportTicket(id, this.reply.trim()), () => this.reply = '');
  }

  markHandled(): void {
    const id = this.detail?.ticket.id;
    if (id) this.run(this.adminService.closeSupportTicket(id));
  }

  reopen(): void {
    const id = this.detail?.ticket.id;
    if (id) this.run(this.adminService.reopenSupportTicket(id));
  }

  /** Ctrl/Cmd + Enter sends the reply. */
  onReplyKeydown(event: KeyboardEvent): void {
    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
      event.preventDefault();
      this.sendReply();
    }
  }

  /** Advertisers: their profile (moderation tools are there). Other accounts: the users table. */
  openAccount(user: AdminSupportTicket['user']): void {
    if (user.role === UserRole.WORKER) {
      this.router.navigate(['/profile'], {queryParams: {id: user.id}, state: {from: this.router.url}});
    } else {
      this.showUser.emit(user.email || user.id);
    }
  }

  roleLabel(role: string, t: any): string {
    return t.admin?.roles?.[role.toLowerCase()] ?? role;
  }

  displayName(user: AdminSupportTicket['user']): string {
    return user.username || user.email || user.id;
  }

  private run(request: ReturnType<AdminService['closeSupportTicket']>, onSuccess?: () => void): void {
    this.busy = true;
    this.errorKey = null;
    request.subscribe({
      next: detail => {
        this.busy = false;
        this.detail = detail;
        onSuccess?.();
        this.load();
        this.scrollToEnd();
      },
      error: (err: HttpErrorResponse) => {
        this.busy = false;
        this.errorKey = supportErrorKey(err.status, 'reply');
      },
    });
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
