import {BaseUser} from "./user.model";

export interface Service{
  id: number;
  name: string;
  description: string;
}

export interface LoginResponse {
  token: string;
  user: BaseUser;
}

export interface SpokenLanguage {
  language: string; // Matches the Language enum (e.g. 'FR', 'EN')
  level: number;    // Between 1 and 4
}

export const CertificationStatus = {
  NOT_CERTIFIED: 'NOT_CERTIFIED',
  PENDING_PHOTO: 'PENDING_PHOTO',
  PENDING_APPROVAL: 'PENDING_APPROVAL',
  NEEDS_REVISION: 'NEEDS_REVISION',
  CERTIFIED: 'CERTIFIED',
  REJECTED: 'REJECTED',
} as const;

export type CertificationStatus = typeof CertificationStatus[keyof typeof CertificationStatus];

export interface CertificationRequest {
  id: number;
  workerId: string;
  workerUsername: string;
  verificationCode: string;
  certificationPhotoUrl?: string;
  status: CertificationStatus;
  underReview: boolean;
  lockedByAdminId?: number;
  createdAt: string;
  processedAt: string;
  lockedAt?: string;
  comment?: string;
  /** Current photos of the profile: only in the admins' list of pending requests. */
  profilePhotoUrls?: string[];
  /** The advertiser's email: only in the admins' list of pending requests. */
  workerEmail?: string | null;
  /** Admins' list only: the selfie with the identity document of the certified age (same person?). */
  ageReferenceUrl?: string | null;
}

export interface AdminLog {
  id: number;
  adminId: string;
  adminName: string;
  /** The admin's account was deleted since: adminId / adminName are the ones it had. */
  adminDeleted?: boolean;
  actionType: string;
  details?: string;
  /** Role of the user (WORKER, CLIENT…), SERVICE, REGION, LEGAL_TEXT or SETTINGS; absent for deleted items (see targetSnapshot) */
  targetType?: string | null;
  targetId?: string | null;
  targetLabel?: string | null;
  /** Email of the targeted account */
  targetEmail?: string | null;
  /** JSON snapshot of a deleted item (ids, name, excerpt) */
  targetSnapshot?: string | null;
  createdAt: string;
}

/** A setting the admins can change (see backend SettingKey). */
export interface AdminSetting {
  key: 'CERTIFICATION_VALIDITY_MONTHS' | 'CERTIFICATION_RENEWAL_MONTHS' | 'STORAGE_LIMIT_MB'
    | 'DIRECTORY_INITIAL_ACCESS_DAYS' | 'DIRECTORY_ACCESS_DAYS_PER_RATING' | 'DIRECTORY_RATING_INTERVAL_MINUTES'
    | 'TERMS_ACCEPTANCE_DAYS' | 'REAL_SMS' | 'REAL_MAIL';
  value: number;
  defaultValue: number;
  min: number;
  max: number;
  /** Only exists on test environments, shown in its own section. */
  testOnly?: boolean;
  /** False when this server cannot apply it (real SMS without a provider, real emails without a saved mail server). */
  available?: boolean;
}

export type ConfigGroupName = 'MAIL' | 'SMS' | 'SITE';

/** One group of the site's configuration (SiteConfigDTO). */
export interface ConfigGroup {
  group: ConfigGroupName;
  /** Saved in the dashboard; false: the server's own configuration is in use. */
  custom: boolean;
  values: Record<string, string>;
  /** For each password, whether one is stored (never the password itself). */
  secrets: Record<string, boolean>;
}

export interface SiteConfig {
  /** Each change asks for the admin's own password (production). */
  passwordRequired: boolean;
  groups: ConfigGroup[];
}

/** An age verification waiting for an admin (AgeVerificationDTO). */
export interface AgeVerificationRequest {
  id: number;
  workerId: string;
  workerUsername: string;
  workerEmail?: string | null;
  /** Birthdate the advertiser declared (yyyy-MM-dd), to compare with the document. */
  declaredBirthdate: string | null;
  /** Private images (identity document front and back, selfie holding it), loaded with the admin token. */
  documentUrl: string;
  documentBackUrl: string;
  selfieUrl: string;
  /** Public profile photos, to compare the face with the selfie. */
  profilePhotoUrls: string[];
  createdAt: string;
  underReview: boolean;
  lockedByAdminId: string | null;
}

/** One sending of an advertiser's identity documents (IdentityDocumentDTO), admins only; private image URLs. */
export interface IdentityDocumentSet {
  id: number;
  frontUrl: string;
  backUrl: string;
  selfieUrl: string;
  submittedAt: string;
  status: 'PENDING_APPROVAL' | 'CERTIFIED' | 'REJECTED' | 'NOT_CERTIFIED';
  decidedAt: string | null;
  /** Generated test data (dev and staging), not a real document. */
  specimen: boolean;
}
