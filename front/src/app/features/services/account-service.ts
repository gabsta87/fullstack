import { Injectable } from '@angular/core';
import {firstValueFrom} from "rxjs";
import {environment} from "../../../environments/environment";
import {HttpClient} from "@angular/common/http";

/** The account's address and the new one waiting for its code, if any. */
export interface EmailChange {
  email: string;
  pendingEmail?: string | null;
  codeExpiresAt?: string | null;
  resendAt?: string | null;
}

@Injectable({
  providedIn: 'root',
})
export class AccountService {
  private base = `${environment.apiBase}/account`;

  constructor(private http: HttpClient) {}

  async updateSettings(data: any): Promise<any> {
    return await firstValueFrom(this.http.patch(`${this.base}/data`, data));
  }

  // ── Email address, changed with a code sent to the new address (the current one stays until then) ──

  emailState(): Promise<EmailChange> {
    return firstValueFrom(this.http.get<EmailChange>(`${this.base}/email`));
  }

  sendEmailCode(email: string, oldPassword: string): Promise<EmailChange> {
    return firstValueFrom(this.http.post<EmailChange>(`${this.base}/email/code`, {email, oldPassword}));
  }

  /** The address changes; the response renews the token (other sessions are closed). */
  confirmEmailCode(code: string): Promise<EmailChange> {
    return firstValueFrom(this.http.post<EmailChange>(`${this.base}/email/verify`, {code}));
  }

  cancelEmailCode(): Promise<EmailChange> {
    return firstValueFrom(this.http.delete<EmailChange>(`${this.base}/email/code`));
  }
}
