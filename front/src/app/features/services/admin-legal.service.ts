import {Injectable} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Observable} from 'rxjs';
import {environment} from '../../../environments/environment';
import {AdminLegalText} from '../models/admin-legal.model';

/** Legal texts tab: every admin reads, publishing needs the LEGAL right (the backend checks it). */
@Injectable({providedIn: 'root'})
export class AdminLegalService {

  private readonly url = `${environment.apiBase}/admin/legal`;

  constructor(private http: HttpClient) {}

  /** The current version of every text in every language. */
  current(): Observable<AdminLegalText[]> {
    return this.http.get<AdminLegalText[]>(this.url);
  }

  /** Every version of a text in a language, newest first. */
  history(key: string, language: string): Observable<AdminLegalText[]> {
    return this.http.get<AdminLegalText[]>(`${this.url}/${encodeURIComponent(key)}/${encodeURIComponent(language)}`);
  }

  /** Adds a version; minorChange keeps the acceptances of the earlier versions. */
  publish(key: string, language: string, content: string, minorChange: boolean): Observable<{ version: number }> {
    return this.http.post<{ version: number }>(this.url, {key, language, content, minorChange});
  }
}
