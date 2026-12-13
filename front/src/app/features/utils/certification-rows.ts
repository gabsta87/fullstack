import {AgeVerificationRequest, CertificationRequest} from '../models/common.model';

/** Kind of request in the Certifications tab: the photo with the code, or the age from an identity document. */
export type CertificationKind = 'photo' | 'age';
export type CertificationFilter = 'all' | CertificationKind;

export type CertificationRow =
  | { kind: 'photo'; id: number; username: string; createdAt: string; underReview: boolean; request: CertificationRequest }
  | { kind: 'age'; id: number; username: string; createdAt: string; underReview: boolean; request: AgeVerificationRequest };

/** Both kinds of pending requests in one list, oldest first, optionally only one kind. */
export function certificationRows(photo: CertificationRequest[], age: AgeVerificationRequest[],
                                  filter: CertificationFilter): CertificationRow[] {
  const rows: CertificationRow[] = [];
  if (filter !== 'age') {
    for (const r of photo) {
      rows.push({kind: 'photo', id: r.id, username: r.workerUsername, createdAt: String(r.createdAt ?? ''), underReview: !!r.underReview, request: r});
    }
  }
  if (filter !== 'photo') {
    for (const r of age) {
      rows.push({kind: 'age', id: r.id, username: r.workerUsername, createdAt: r.createdAt ?? '', underReview: r.underReview, request: r});
    }
  }
  return rows.sort((a, b) => a.createdAt.localeCompare(b.createdAt));
}

/**
 * Reference images of the request, as the admin checks them: the certification photo with the code,
 * or the identity document and the selfie holding it.
 */
export function referenceImages(row: CertificationRow): string[] {
  if (row.kind === 'photo') {
    return [row.request.certificationPhotoUrl, row.request.ageReferenceUrl].filter((u): u is string => !!u);
  }
  return [row.request.documentUrl, row.request.documentBackUrl, row.request.selfieUrl].filter(Boolean);
}

/** Current photos of the profile, to compare with the reference images. */
export function profileImages(row: CertificationRow): string[] {
  return (row.request.profilePhotoUrls ?? []).filter(Boolean);
}

/** Every image of the row in the full-size view: the reference images first, then the profile photos. */
export function rowImages(row: CertificationRow): string[] {
  return [...referenceImages(row), ...profileImages(row)];
}
