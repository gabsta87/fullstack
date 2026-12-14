import {PresenceStay} from '../utils/presence';
import {Injectable} from '@angular/core';
import {BehaviorSubject, firstValueFrom, Observable, of} from "rxjs";
import {HttpClient, HttpErrorResponse} from "@angular/common/http";
import {tap} from "rxjs/operators";
import {environment} from "../../../environments/environment";
import {WorkerPrivateProfile, WorkerProfileUpdate} from "../models/user.model";
import {Comment} from "../models/items.model";

/** Media storage of the worker, in bytes. */
export interface StorageUsage {
  usedBytes: number;
  maxBytes: number;
}

/** Refreshes used over the last 24 hours; nextAvailableAt: when one is possible again (null: now). */
export interface RefreshStatus {
  used: number;
  max: number;
  nextAvailableAt: string | null;
}

@Injectable({ providedIn: 'root' })
export class WorkerAccountService {
  private base = `${environment.apiBase}/account/worker`;
  private accountSubject = new BehaviorSubject<WorkerPrivateProfile | null>(null);
  /** Refreshed after each media upload / deletion. */
  readonly storage$ = new BehaviorSubject<StorageUsage | null>(null);

  constructor(private http: HttpClient) { }

  getCurrentAccount(): Observable<WorkerPrivateProfile> {
    const current = this.accountSubject.value;
    if (current) return of(current);

    return this.http.get<WorkerPrivateProfile>(`${this.base}/me`).pipe(
      tap(account => this.accountSubject.next(account))
    );
  }

  async refreshAccount(): Promise<WorkerPrivateProfile> {
    const account = await firstValueFrom(
      this.http.get<WorkerPrivateProfile>(`${this.base}/me`)
    );
    this.accountSubject.next(account);
    return account;
  }

  async refreshStorage(): Promise<void> {
    try {
      this.storage$.next(await firstValueFrom(this.http.get<StorageUsage>(`${this.base}/storage`)));
    } catch (err) {
      console.warn('Could not load the storage usage', err);
    }
  }

  updateCache(account: WorkerPrivateProfile) {
    this.accountSubject.next(account);
  }

  clearCache() {
    this.accountSubject.next(null);
  }

  listenToMyAccount(): Observable<WorkerPrivateProfile | null> {
    return this.accountSubject.asObservable();
  }

  /** Refreshes (back to the top of the gallery) used over the last 24 hours. */
  getRefreshStatus(): Promise<RefreshStatus> {
    return firstValueFrom(this.http.get<RefreshStatus>(`${this.base}/refresh`));
  }

  /**
   * @param shortDescription the card's short message, saved with the refresh (undefined: unchanged, empty: removed)
   * @return the new status; done false when the daily refreshes are used (429, nothing changed)
   */
  async refreshGallery(shortDescription?: string): Promise<{ done: boolean; status: RefreshStatus }> {
    try {
      const body = shortDescription === undefined ? {} : { shortDescription };
      const status = await firstValueFrom(this.http.post<RefreshStatus>(`${this.base}/refresh`, body));
      // The message, the availability and the inactivity date changed with it
      void this.refreshAccount().catch(err => console.warn('Could not reload the profile after the refresh', err));
      return { done: true, status };
    } catch (err) {
      if ((err as HttpErrorResponse)?.status === 429 && (err as HttpErrorResponse).error?.max) {
        return { done: false, status: (err as HttpErrorResponse).error as RefreshStatus };
      }
      throw err;
    }
  }

  /** Flags a comment of one's own profile: hidden from the public until an admin deletes or restores it. */
  flagComment(commentId: number, reason: string | null): Promise<Comment> {
    return firstValueFrom(this.http.put<Comment>(`${this.base}/comments/${commentId}/flag`, { reason: reason?.trim() || null }));
  }

  async setAvailability(available: boolean): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.patch<WorkerPrivateProfile>(`${this.base}/availability`, { available }));
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async setVisibility(hidden: boolean): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.patch<WorkerPrivateProfile>(`${this.base}/visibility`, { hidden }));
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  /** Saves the whole presence calendar (a forecast shown on the profile); returns the stays not over yet. */
  async savePresence(periods: PresenceStay[]): Promise<PresenceStay[]> {
    const saved = await firstValueFrom(this.http.put<PresenceStay[]>(`${this.base}/presence`,
      {periods: periods.map(({start, end, zoneId}) => ({start, end, zoneId}))}));
    const current = this.accountSubject.value;
    if (current) this.accountSubject.next({...current, presence: saved});
    return saved;
  }

  async updateProfile(data: WorkerProfileUpdate): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.patch<WorkerPrivateProfile>(`${this.base}/profile`, data)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  /** Sends a code by SMS to this number; it replaces the profile's number once the code is confirmed. */
  async sendPhoneCode(phone: string, language: string): Promise<WorkerPrivateProfile> {
    return this.refreshWith(this.http.post<WorkerPrivateProfile>(`${this.base}/phone/code`, {phone, language}));
  }

  async confirmPhoneCode(code: string): Promise<WorkerPrivateProfile> {
    return this.refreshWith(this.http.post<WorkerPrivateProfile>(`${this.base}/phone/verify`, {code}));
  }

  /** Gives up the number waiting for its code (the profile keeps its number). */
  async cancelPhoneCode(): Promise<WorkerPrivateProfile> {
    return this.refreshWith(this.http.delete<WorkerPrivateProfile>(`${this.base}/phone/code`));
  }

  private async refreshWith(request: Observable<WorkerPrivateProfile>): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(request);
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async updateServices(services: number[]): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.patch<WorkerPrivateProfile>(`${this.base}/updateservices`, services)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async uploadMedia(files: File[]): Promise<WorkerPrivateProfile> {
    const fd = new FormData();
    files.forEach(file => {
      fd.append('files', file, file.name);
    });
    const updatedProfile = await firstValueFrom(this.http.post<WorkerPrivateProfile>(`${this.base}/media`, fd));
    this.accountSubject.next(updatedProfile);
    void this.refreshStorage();
    return updatedProfile;
  }

  async deletePhoto(photoId: string): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(this.http.delete<WorkerPrivateProfile>(`${this.base}/photos/${photoId}`));
    this.accountSubject.next(updatedAccount);
    void this.refreshStorage();
    return updatedAccount;
  }

  async setMainPhoto(photoId: string): Promise<any> {
    const updatedAccount = await firstValueFrom(this.http.patch<WorkerPrivateProfile>(`${this.base}/photos/${photoId}/main`, {}));
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async reorderPhotos(orderedIds: string[]): Promise<any> {
    const updatedAccount = await firstValueFrom(
      this.http.patch<WorkerPrivateProfile>(`${this.base}/photos/reorder`, orderedIds)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  /** Every published photo and video (certification photos stay). */
  async deleteAllMedia(): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(this.http.delete<WorkerPrivateProfile>(`${this.base}/media`));
    this.accountSubject.next(updatedAccount);
    void this.refreshStorage();
    return updatedAccount;
  }

  async deleteVideo(videoId: string): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(this.http.delete<WorkerPrivateProfile>(`${this.base}/videos/${videoId}`));
    this.accountSubject.next(updatedAccount);
    void this.refreshStorage();
    return updatedAccount;
  }

  async requestCertification(): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.get<WorkerPrivateProfile>(`${this.base}/request-certification`)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async uploadCertificationPhoto(formData: FormData): Promise<WorkerPrivateProfile> {
    const updatedAccount = await firstValueFrom(
      this.http.post<WorkerPrivateProfile>(`${this.base}/certification-photo`, formData)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  /** Sends the identity document and the selfie holding it (age certification). */
  /** The identity document's front and back and a selfie holding it (age certification). */
  async sendAgeVerification(document: File, documentBack: File, selfie: File): Promise<WorkerPrivateProfile> {
    const formData = new FormData();
    formData.append('document', document);
    formData.append('documentBack', documentBack);
    formData.append('selfie', selfie);
    const updatedAccount = await firstValueFrom(
      this.http.post<WorkerPrivateProfile>(`${this.base}/age-verification`, formData)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }

  async updateSpokenLanguages(profileLanguages: { language: string; level: number }[]) {

    const payload = { languages: profileLanguages };
    const updatedAccount: WorkerPrivateProfile = await firstValueFrom(
      this.http.post<WorkerPrivateProfile>(`${this.base}/spoken-languages`, payload)
    );
    this.accountSubject.next(updatedAccount);
    return updatedAccount;
  }
}
