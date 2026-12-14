import {ChangeDetectionStrategy, Component, DestroyRef, ElementRef, inject, Input, OnInit, ViewChild} from '@angular/core';
import {CommonModule} from '@angular/common';
import {FormsModule} from '@angular/forms';
import {takeUntilDestroyed} from '@angular/core/rxjs-interop';
import {HttpErrorResponse} from '@angular/common/http';
import {IonButton, IonIcon, IonSpinner, IonItem, IonSelect, IonSelectOption} from '@ionic/angular';
import {addIcons} from 'ionicons';
import {addOutline, sendOutline} from 'ionicons/icons';
import {LanguageManagerService} from '../../services/language-manager.service';
import {SupportService} from '../../services/support.service';
import {SupportTicket} from '../../models/support.model';
import {InputLimits} from '../../utils/input-limits';
import {canSend, supportErrorKey, ticketStatusKey, defaultTicket, sortTickets} from '../../utils/support';

/**
 * "Contact us" for visitors and advertisers, in the Messages tab of their account page: their conversations with the admins.
 * One column: the open conversation takes the whole width. Usually there is one request; when there are several,
 * a compact list above lets the user switch, and the most recent one opens by itself.
 */
@Component({
  selector: 'app-support',
  imports: [CommonModule, FormsModule, IonIcon, IonButton, IonSpinner, IonItem, IonSelect, IonSelectOption],
  templateUrl: './support.component.html',
  styleUrls: ['./support.component.scss'],
  changeDetection: ChangeDetectionStrategy.Eager,
})
export class SupportComponent implements OnInit {

  /** Takes the whole width of the page (advertiser's profile page), instead of a centered column. */
  @Input() fullWidth = false;

  @ViewChild('thread') thread?: ElementRef<HTMLElement>;

  readonly limits = InputLimits;
  readonly statusKey = ticketStatusKey;
  readonly canSend = canSend;

  tickets: SupportTicket[] | null = null;
  /** The open conversation (with its messages). */
  selected: SupportTicket | null = null;
  /** The new-request form is shown instead of a conversation. */
  composing = false;

  subject = '';
  message = '';
  reply = '';
  sending = false;
  /** Key of the "support" translation section, shown under the form that failed. */
  errorKey: string | null = null;

  private readonly destroyRef = inject(DestroyRef);

  constructor(public languageService: LanguageManagerService, private supportService: SupportService) {
    addIcons({addOutline, sendOutline});
  }

  ngOnInit(): void {
    this.loadTickets();
    // An admin replied, closed or reopened one of the tickets: refresh what is shown
    this.supportService.ticketChanged$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(id => {
      this.loadTickets();
      if (this.selected?.id === id) this.open(id);
    });
  }

  loadTickets(): void {
    this.supportService.myTickets().subscribe({
      next: tickets => {
        this.tickets = sortTickets(tickets);
        // First visit with no conversation yet: go straight to the form
        if (tickets.length === 0 && !this.selected) this.startNew();
        // Otherwise the most recent active conversation is open at once
        else if (!this.selected && !this.composing) {
          const first = defaultTicket(tickets);
          if (first) this.open(first.id);
        }
      },
      error: err => {
        console.error('Could not load the support tickets', err);
        this.tickets = [];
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
    this.supportService.ticket(id).subscribe({
      next: ticket => {
        this.selected = ticket;
        this.scrollToEnd();
        if (ticket.unread) {
          this.supportService.markRead(id).subscribe({
            next: () => this.markReadLocally(id),
            error: err => console.warn('Could not mark the ticket as read', err),
          });
        }
      },
      error: err => console.error('Could not open the support ticket', err),
    });
  }

  /** Gives up the new request: back to the most recent active conversation. */
  cancelNew(): void {
    this.composing = false;
    this.errorKey = null;
    const first = defaultTicket(this.tickets ?? []);
    if (first) this.open(first.id);
  }

  /** A conversation picked in the list (the list also reports the value set by the page: ignored). */
  choose(id: number | null | undefined): void {
    if (id == null || id === this.selected?.id) return;
    this.open(id);
  }

  sendNew(): void {
    if (this.sending || !canSend(this.subject, InputLimits.SUPPORT_SUBJECT_MAX)
      || !canSend(this.message, InputLimits.SUPPORT_MESSAGE_MAX)) return;
    this.sending = true;
    this.errorKey = null;
    this.supportService.open(this.subject.trim(), this.message.trim()).subscribe({
      next: ticket => {
        this.sending = false;
        this.subject = '';
        this.message = '';
        this.composing = false;
        this.selected = ticket;
        this.tickets = [ticket, ...(this.tickets ?? [])];
        this.scrollToEnd();
      },
      error: (err: HttpErrorResponse) => {
        this.sending = false;
        this.errorKey = supportErrorKey(err.status, 'open');
      },
    });
  }

  sendReply(): void {
    const ticket = this.selected;
    if (!ticket || this.sending || !canSend(this.reply, InputLimits.SUPPORT_MESSAGE_MAX)) return;
    this.sending = true;
    this.errorKey = null;
    this.supportService.reply(ticket.id, this.reply.trim()).subscribe({
      next: updated => {
        this.sending = false;
        this.reply = '';
        this.selected = updated;
        this.tickets = [{...updated, messages: null},
          ...(this.tickets ?? []).filter(t => t.id !== updated.id)]; // most recent first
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
    this.tickets = (this.tickets ?? []).map(t => t.id === id ? {...t, unread: false} : t);
  }

  private scrollToEnd(): void {
    setTimeout(() => {
      const el = this.thread?.nativeElement;
      if (el) el.scrollTop = el.scrollHeight;
    });
  }
}
