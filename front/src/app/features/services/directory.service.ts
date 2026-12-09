import { Injectable } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  DirectoryAdminRating, DirectoryAdminRatingGroup, DirectoryConfig, DirectoryGroupBy, DirectoryLookup, DirectoryPage, DirectoryRatingFilter,
  DirectoryRatingRequest, DirectoryStatus, DirectoryGroupSort} from '../models/directory.model';

/**
 * Phone directory, through the Venus backend (the browser never talks to the directory itself).
 * Phone hashes always travel in request bodies, never in URLs.
 */
@Injectable({ providedIn: 'root' })
export class DirectoryService {
  private workerBase = `${environment.apiBase}/account/worker/directory`;
  private adminBase = `${environment.apiBase}/admin/directory`;

  constructor(private http: HttpClient) {}

  // ── Advertisers ──

  status(): Promise<DirectoryStatus> {
    return firstValueFrom(this.http.get<DirectoryStatus>(`${this.workerBase}/status`));
  }

  lookup(phoneHash: string): Promise<DirectoryLookup> {
    return firstValueFrom(this.http.post<DirectoryLookup>(`${this.workerBase}/lookup`, { phoneHash }));
  }

  /** Rates a number or changes one's rating; returns the new status (access, next rating). */
  rate(request: DirectoryRatingRequest): Promise<DirectoryStatus> {
    return firstValueFrom(this.http.put<DirectoryStatus>(`${this.workerBase}/rating`, request));
  }

  remove(phoneHash: string): Promise<void> {
    return firstValueFrom(this.http.post<void>(`${this.workerBase}/rating/remove`, { phoneHash }));
  }

  // ── Admins ──

  ratings(filter: DirectoryRatingFilter, page: number, size: number): Promise<DirectoryPage<DirectoryAdminRating>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (filter.workerId) params = params.set('workerId', filter.workerId);
    if (filter.entryId != null) params = params.set('entryId', filter.entryId);
    if (filter.hidden != null) params = params.set('hidden', filter.hidden);
    if (filter.q) params = params.set('q', filter.q);
    return firstValueFrom(this.http.get<DirectoryPage<DirectoryAdminRating>>(`${this.adminBase}/ratings`, { params }));
  }

  /** The ratings grouped by author or by number, with the same search, sorted on one column. */
  groups(by: DirectoryGroupBy, filter: DirectoryRatingFilter, sort: DirectoryGroupSort, descending: boolean,
         page: number, size: number): Promise<DirectoryPage<DirectoryAdminRatingGroup>> {
    let params = new HttpParams().set('by', by).set('sort', sort).set('desc', descending).set('page', page).set('size', size);
    if (filter.hidden != null) params = params.set('hidden', filter.hidden);
    if (filter.q) params = params.set('q', filter.q);
    return firstValueFrom(this.http.get<DirectoryPage<DirectoryAdminRatingGroup>>(`${this.adminBase}/ratings/groups`, { params }));
  }

  hide(ratingId: number, reason: string | null): Promise<DirectoryAdminRating> {
    return firstValueFrom(this.http.post<DirectoryAdminRating>(`${this.adminBase}/ratings/${ratingId}/hide`, { reason }));
  }

  unhide(ratingId: number): Promise<DirectoryAdminRating> {
    return firstValueFrom(this.http.post<DirectoryAdminRating>(`${this.adminBase}/ratings/${ratingId}/unhide`, {}));
  }

  delete(ratingId: number): Promise<void> {
    return firstValueFrom(this.http.delete<void>(`${this.adminBase}/ratings/${ratingId}`));
  }

  config(): Promise<DirectoryConfig> {
    return firstValueFrom(this.http.get<DirectoryConfig>(`${this.adminBase}/config`));
  }

  /** Super admins only (the backend refuses the others). Empty removes the address. */
  updateConfig(url: string | null): Promise<DirectoryConfig> {
    return firstValueFrom(this.http.put<DirectoryConfig>(`${this.adminBase}/config`, { url }));
  }

  /** Super admins: pairs with the directory at this address, with the one-time code of its logs. */
  pair(url: string, code: string): Promise<DirectoryConfig> {
    return firstValueFrom(this.http.post<DirectoryConfig>(`${this.adminBase}/pair`, { url, code }));
  }

  /** Super admins: replaces the paired key by a new one. */
  renewKey(): Promise<DirectoryConfig> {
    return firstValueFrom(this.http.post<DirectoryConfig>(`${this.adminBase}/renew-key`, {}));
  }
}
