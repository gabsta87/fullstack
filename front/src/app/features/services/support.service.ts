import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {BehaviorSubject, Observable, Subject, tap} from 'rxjs';
import {environment} from '../../../environments/environment';
import {AuthService} from './auth.service';
import {UserRole} from '../models/roles';
import {SupportTicket} from '../models/support.model';

/**
 * Support messages, user side (visitors and advertisers): open a ticket, follow the conversation,
 * and the number of admin replies not read yet (badge on the "Contact us" button).
 */
@Injectable({providedIn: 'root'})
export class SupportService {

  private readonly baseUrl = `${environment.apiBase}/account/support`;

  private unreadSubject = new BehaviorSubject<number>(0);
  /** Tickets with an admin reply the user has not opened yet. */
  readonly unreadCount$ = this.unreadSubject.asObservable();

  private changedSubject = new Subject<number>();
  /** Id of a ticket that changed on the admin side (reply, closed, reopened): open pages reload it. */
  readonly ticketChanged$ = this.changedSubject.asObservable();

  constructor(private http: HttpClient, private authService: AuthService) {
    this.authService.isAuthenticated$.subscribe(isAuth => {
      if (isAuth && SupportService.canWrite(this.authService.getUser()?.role)) {
        this.refreshUnreadCount();
      } else {
        this.unreadSubject.next(0);
      }
    });
    this.authService.supportUpdates$.subscribe(ticketId => {
      this.refreshUnreadCount();
      this.changedSubject.next(ticketId);
    });
  }

  /** Admins answer from the dashboard: only visitors and advertisers write here. */
  static canWrite(role: string | undefined | null): boolean {
    return role === UserRole.CLIENT || role === UserRole.WORKER;
  }

  refreshUnreadCount(): void {
    this.http.get<{ count: number }>(`${this.baseUrl}/unread-count`).subscribe({
      next: r => this.unreadSubject.next(r.count),
      error: err => console.warn('Could not load the unread support messages', err),
    });
  }

  myTickets(): Observable<SupportTicket[]> {
    return this.http.get<SupportTicket[]>(`${this.baseUrl}/tickets`);
  }

  ticket(id: number): Observable<SupportTicket> {
    return this.http.get<SupportTicket>(`${this.baseUrl}/tickets/${id}`);
  }

  open(subject: string, message: string): Observable<SupportTicket> {
    return this.http.post<SupportTicket>(`${this.baseUrl}/tickets`, {subject, message});
  }

  reply(ticketId: number, content: string): Observable<SupportTicket> {
    return this.http.post<SupportTicket>(`${this.baseUrl}/tickets/${ticketId}/messages`, {content});
  }

  /** The user opened the ticket: its reply is no longer "new". */
  markRead(ticketId: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/tickets/${ticketId}/read`, {}).pipe(
      tap(() => this.refreshUnreadCount())
    );
  }
}
