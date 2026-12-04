import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {BehaviorSubject, Observable, Subject, tap} from 'rxjs';
import {environment} from '../../../environments/environment';
import {AuthService} from './auth.service';
import {AdminConversation} from '../models/admin-conversation.model';

/**
 * Private conversations between two admins (Messages tab of the admin account page):
 * only the two admins read them. Also the number of conversations with an unread message (badges).
 */
@Injectable({providedIn: 'root'})
export class AdminConversationService {

  private readonly baseUrl = `${environment.apiBase}/account/admin/conversations`;

  private unreadSubject = new BehaviorSubject<number>(0);
  readonly unreadCount$ = this.unreadSubject.asObservable();

  private changedSubject = new Subject<number>();
  /** Id of a conversation that changed (new message, read elsewhere): open pages reload it. */
  readonly changed$ = this.changedSubject.asObservable();

  constructor(private http: HttpClient, private authService: AuthService) {
    this.authService.isAuthenticated$.subscribe(isAuth => {
      if (isAuth && this.authService.isActiveAdmin) this.refreshUnreadCount();
      else this.unreadSubject.next(0);
    });
    this.authService.adminConversationUpdates$.subscribe(id => {
      this.refreshUnreadCount();
      this.changedSubject.next(id);
    });
  }

  refreshUnreadCount(): void {
    this.http.get<{ count: number }>(`${this.baseUrl}/unread-count`).subscribe({
      next: r => this.unreadSubject.next(r.count),
      error: err => console.warn('Could not load the unread admin conversations', err),
    });
  }

  mine(): Observable<AdminConversation[]> {
    return this.http.get<AdminConversation[]>(this.baseUrl);
  }

  one(id: number): Observable<AdminConversation> {
    return this.http.get<AdminConversation>(`${this.baseUrl}/${id}`);
  }

  start(recipientId: string, subject: string, message: string): Observable<AdminConversation> {
    return this.http.post<AdminConversation>(this.baseUrl, {recipientId, subject, message})
      .pipe(tap(() => this.refreshUnreadCount()));
  }

  reply(id: number, content: string): Observable<AdminConversation> {
    return this.http.post<AdminConversation>(`${this.baseUrl}/${id}/messages`, {content});
  }

  markRead(id: number): Observable<void> {
    return this.http.post<void>(`${this.baseUrl}/${id}/read`, {})
      .pipe(tap(() => this.refreshUnreadCount()));
  }
}
