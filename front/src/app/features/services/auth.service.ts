import { Injectable, NgZone } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';
import {BehaviorSubject, Observable, of, Subject} from 'rxjs';
import { tap, map, catchError } from 'rxjs/operators';
import { environment } from "../../../environments/environment";
import { BaseUser } from '../models/user.model';
import { ClientAccountService } from './client-account.service';
import { WorkerAccountService } from './worker-account.service';
import {AdminRight, UserRole} from "../models/roles";
import {hasAdminRight} from "../utils/admin-rights";
import {LoginResponse} from "../models/common.model";

@Injectable({ providedIn: 'root' })
export class AuthService {
  private baseUrl = `${environment.apiBase}/auth`;
  private accountUrl = `${environment.apiBase}/account`;
  private sessionCache: { value: boolean; expires: number } | null = null;
  private redirectUrl = '';
  private currentAccount : BaseUser | null = null;

  private isAuthenticatedSubject = new BehaviorSubject<boolean>(false);
  public isAuthenticated$ = this.isAuthenticatedSubject.asObservable();

  private eventSource: EventSource | null = null;

  /** Id of a support ticket an admin answered, closed or reopened (live, from the account stream). */
  private supportUpdatesSubject = new Subject<number>();
  public supportUpdates$ = this.supportUpdatesSubject.asObservable();
  /** Id of an admin's private conversation that changed (admins only). */
  private adminConversationUpdatesSubject = new Subject<number>();
  public adminConversationUpdates$ = this.adminConversationUpdatesSubject.asObservable();

  constructor(
    private http: HttpClient,
    private router : Router,
    private workerService : WorkerAccountService,
    private clientService : ClientAccountService,
    private zone: NgZone
  ) {}

  public getDecodedToken(): any {
    const token = localStorage.getItem('auth_token');
    if (!token) return null;
    try {
      return JSON.parse(atob(token.split('.')[1]));
    } catch (e) {
      return null;
    }
  }

  login(email: string, password: string): Observable<BaseUser> {
    this.setRedirectUrl("");
    return this.http.post<LoginResponse>(`${this.baseUrl}/login`, { email, password }).pipe(
      tap((response) => {
        localStorage.setItem('auth_token', response.token);
        this.currentAccount = response.user;
        this.isAuthenticatedSubject.next(true);

        setTimeout(() => this.establishRealTimeStream(), 200);
      }),
      map(response => response.user)
    );
  }

  checkSession(): Observable<boolean> {
    if (this.sessionCache && Date.now() < this.sessionCache.expires) {
      return of(this.sessionCache.value);
    }

    return this.http.get<BaseUser>(`${this.baseUrl}/session-check`).pipe(
      tap((user) => {
        this.currentAccount = user;
        this.isAuthenticatedSubject.next(true);
        this.sessionCache = { value: true, expires: Date.now() + 60_000 };
        this.establishRealTimeStream();
      }),
      map(() => true),
      catchError((err: HttpErrorResponse) => {
        // Only a refused token ends the session; a network error or a server failure keeps it for next time.
        if (err.status === 401 || err.status === 403) {
          this.handleLocalLogout();
        }
        return of(false);
      })
    );
  }

  logout(): Observable<any> {
    return this.http.post(`${this.baseUrl}/logout`, {}).pipe(
      tap(() => this.handleLocalLogout()),
      catchError(() => {
        this.handleLocalLogout();
        return of(null);
      })
    );
  }

  private establishRealTimeStream() {
    if (this.eventSource) return;
    const token = localStorage.getItem('auth_token');
    if (!token) return;

    this.eventSource = new EventSource(`${this.accountUrl}/stream?token=${token}`);

    this.eventSource.addEventListener('account-update', (event: MessageEvent) => {
      this.zone.run(() => {
        this.applyAccountUpdate(JSON.parse(event.data));
      });
    });

    this.eventSource.addEventListener('support-update', (event: MessageEvent) => {
      this.zone.run(() => this.supportUpdatesSubject.next(Number(event.data)));
    });

    this.eventSource.addEventListener('admin-conversation-update', (event: MessageEvent) => {
      this.zone.run(() => this.adminConversationUpdatesSubject.next(Number(event.data)));
    });

    this.eventSource.addEventListener('session-expired', () => {
      this.zone.run(() => {
        this.handleLocalLogout();
        this.router.navigate(['/']); // Banned or deleted account
      });
    });

    this.eventSource.onerror = () => {
      this.zone.run(() => {
        console.warn('SSE stream interrupted (reconnecting automatically)');
      });
    };
  }

  /**
   * Pushes a live account update (SSE "account-update") to the right cache.
   * The role comes from the account itself (the JWT carries no role claim).
   */
  applyAccountUpdate(updatedAccount: any) {
    const role = updatedAccount?.role ?? this.currentAccount?.role;
    if (role === UserRole.CLIENT) {
      this.clientService.updateCache(updatedAccount);
    } else if (role === UserRole.WORKER) {
      this.workerService.updateCache(updatedAccount);
    }
  }

  public closeStream() {
    if (this.eventSource) {
      this.eventSource.close();
      this.eventSource = null;
    }
  }

  private handleLocalLogout() {
    this.closeStream();
    localStorage.removeItem('auth_token');
    this.isAuthenticatedSubject.next(false);
    this.sessionCache = null;
    this.currentAccount = null;
    this.workerService.clearCache();
    this.clientService.clearCache();
  }

  requestPasswordReset(email: string): Observable<string> {
    const formData = new FormData();
    formData.append('email', email);

    return this.http.post(`${this.baseUrl}/reset-password`, formData, {
      responseType: 'text'
    });
  }

  confirmPasswordReset(token: string, newPassword: string): Observable<string> {
    const formData = new FormData();
    formData.append('resetToken', token);
    formData.append('newPassword', newPassword);
    return this.http.post(`${environment.apiBase}/auth/reset-password/confirm`, formData, {
      responseType: 'text'
    });
  }

  get isAuthenticated(): boolean { return this.isAuthenticatedSubject.value; }
  get isAdmin(): boolean { return this.currentAccount?.role === UserRole.ADMIN || this.currentAccount?.role === UserRole.SUPER_ADMIN; }
  /** An admin who may use the admin area: a pseudonym is chosen (the server checks it too). */
  get isActiveAdmin(): boolean { return this.isAdmin && !this.currentAccount?.pseudonymMissing; }
  get isSuperAdmin(): boolean { return this.currentAccount?.role === UserRole.SUPER_ADMIN; }
  /** True if the signed-in admin holds this right (a super admin holds them all). Hides UI only: the backend checks. */
  hasRight(right: AdminRight): boolean {
    return hasAdminRight(this.currentAccount, right);
  }
  /** Reloads the account from the server (e.g. after another admin changed our rights). */
  reloadAccount(): void {
    this.sessionCache = null;
    this.checkSession().subscribe();
  }
  getUser(): BaseUser | null { return this.currentAccount; }
  /** After the advertiser accepted the worker terms (the server checked the version). */
  setTermsPending(pending: boolean) {
    if (this.currentAccount) {
      this.currentAccount = { ...this.currentAccount, termsPending: pending,
        termsDeadline: pending ? this.currentAccount.termsDeadline : null };
    }
  }
  setRedirectUrl(url: string) { this.redirectUrl = url; }
}
