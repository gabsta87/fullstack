import {PresenceStay} from '../utils/presence';
import type { AdminRight as AdminRightName } from './roles';
import { PhotoItem, Comment, VideoItem } from "./items.model";
import { GeographicZone, GeographicZoneWithParent } from "./filter.model";
import {CertificationRequest, SpokenLanguage} from "./common.model";

export type UserRole = 'WORKER' | 'CLIENT' | 'ADMIN' | 'SUPER_ADMIN';
export type LanguageCode = 'EN' | 'FR' | 'IT' | 'DE' | 'ES';

export interface BaseUser {
  id: string;
  username: string;
  role: UserRole;
  /** Effective rights of an admin (every right for a super admin); null for the other accounts. */
  rights?: AdminRightName[] | null;
  /** An advertiser who has not accepted the current worker terms (profile hidden until then); null for others. */
  termsPending?: boolean | null;
  /** While termsPending: until when the profile stays public (a new version was published); null once hidden. */
  termsDeadline?: string | null;
  /** An admin without a pseudonym yet: only their account is open to them (the server refuses the rest). */
  pseudonymMissing?: boolean | null;
  email?: string;
  geographicZone: GeographicZone | null;
  language?: LanguageCode;
}

// ==========================================
// 1. WORKER PROFILES
// ==========================================

// Matches WorkerMinimalProfileDTO
export interface WorkerMinimalProfile extends BaseUser {
  age?: number;
  available: boolean;
  bodyType?: string;
  eyeColor?: string;
  hairColor?: string;
  isCertified: boolean;
  shortDescription: string;
  galleryIndex?: number;
  servicesId: number[];
  mainThumbUrl?: string;
  certifiedAt?: string;
  /** Last refresh (back to the top of the gallery), shown as "refreshed … ago" */
  lastRefreshed?: string;
}

// Matches WorkerPublicFullProfileDTO
export interface WorkerPublicFullProfile extends WorkerMinimalProfile {
  banned: boolean;
  locked: boolean;
  phone?: string;
  /** Optional address, as precise as the advertiser chose (street, district or full address). */
  address?: string | null;
  /** Presence calendar (a forecast, never a booking): the stays not over yet; empty when none was set. */
  presence?: PresenceStay[];
  description?: string;
  photos: PhotoItem[];
  videos: VideoItem[];
  languages: string[];
  comments : Comment[];
  spokenLanguages: SpokenLanguage[];
  /** Age checked by an admin on an identity document (shield next to the age). */
  ageCertified?: boolean;
}

/** The advertiser's age verification request (WorkerFullProfileDTO.ageVerification). */
export interface AgeVerificationState {
  status: 'PENDING_APPROVAL' | 'CERTIFIED' | 'REJECTED' | 'NOT_CERTIFIED';
  /** Reason of a refusal or a revocation. */
  comment?: string | null;
  sentAt?: string | null;
}

// Matches WorkerFullProfileDTO (private profile of the logged-in worker)
export interface WorkerPrivateProfile extends WorkerPublicFullProfile {
  birthdate?: string;
  certificationRequest?: CertificationRequest;
  /** Code to hold on the certification photo (also in certificationRequest) */
  verificationCode?: string | null;
  /** End of the current certification and start of its renewal period (set by the server at approval). */
  certificationExpiresAt?: string | null;
  certificationRenewableFrom?: string | null;
  adminCertificationFeedback?: string;
  /** When the profile turns unavailable without a refresh (in the past: it already is) */
  inactiveFrom?: string | null;
  expirationDate?: string;
  hidden : boolean;
  spokenLanguages: SpokenLanguage[];
  reviews: Comment[];
  ageVerification?: AgeVerificationState | null;
  /** Birthdate read on the identity documents (the profile's birthdate, locked once certified). */
  ageCertifiedBirthdate?: string | null;
  ageDisplay?: AgeDisplay;
  chosenAge?: number | null;
  /** The age shown to visitors (null: hidden). */
  displayedAge?: number | null;
  /** The phone number was confirmed with a code received by SMS (required to publish). */
  phoneVerified?: boolean;
  /** A number waiting for its SMS code (the profile keeps its number until then), when the code ends, next code. */
  pendingPhone?: string | null;
  phoneCodeExpiresAt?: string | null;
  phoneResendAt?: string | null;
}

// ==========================================
// 2. CLIENT & ADMIN ACCOUNTS
// ==========================================

// Matches ClientDTO
export interface ClientProfile extends BaseUser {
  favorites: WorkerMinimalProfile[];
  reviews: Comment[];
}

// Matches AdminDTO
export interface AdminProfile extends BaseUser {}

// Matches AdminUserDTO (admin dashboard)
export interface AdminUser {
  id: string;
  username: string;
  email: string;
  role: UserRole;
  language?: string;
  birthdate?: string;
  phone?: string;
  available: boolean;
  banned: boolean;
  locked: boolean;
  hidden : boolean;
  certificationStatus?: string;
  verificationCode?: string;
  certifiedAt?: string;
  /** Valid certification right now (certificationStatus may be a renewal in progress meanwhile). */
  certified?: boolean;
  certificationExpiresAt?: string | null;
  certificationRequestDate?: string;
  description?: string;
  servicesId: number[];
  geographicZone: GeographicZoneWithParent | null;
  /** Why a worker profile is not public: USERNAME, PHONE, PHOTOS…, MINOR, BANNED, LOCKED, HIDDEN, EXPIRED. */
  profileIssues?: string[];
  /** Registration (ISO instant). */
  createdAt?: string;
  /** Advertisers: when the account was closed (identity documents kept), null otherwise. */
  closedAt?: string | null;
}

// ==========================================
// 3. UPDATES
// ==========================================

export interface WorkerProfileUpdate {
  username?: string;
  description?: string;
  shortDescription?: string;
  geographicZoneId?: number;
  bodyType?: string;
  servicesId?: number[];
  eyeColor?: string;
  hairColor?: string;
  phone?: string;
  mainPhotoId?: string;
  birthdate?: string;
  ageDisplay?: AgeDisplay;
  chosenAge?: number | null;
  address?: string;
}

/** What the profile says about the age (mirror of common/AgeDisplay): certified age with badge, chosen age, nothing. */
export type AgeDisplay = 'REAL' | 'CHOSEN' | 'HIDDEN';

/** An admin in the team table (Administration tab), mirror of AdminDTO. */
export interface TeamAdmin {
  id: string;
  username: string;
  email: string;
  role: UserRole;
  /** Effective rights (every right for a super admin). */
  rights: AdminRightName[];
  locked: boolean;
  banned: boolean;
  /** Connected right now (admin stream open). */
  online: boolean;
}
