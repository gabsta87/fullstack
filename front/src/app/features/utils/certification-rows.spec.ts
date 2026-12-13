import {certificationRows, profileImages, referenceImages, rowImages} from './certification-rows';
import {AgeVerificationRequest, CertificationRequest} from '../models/common.model';

describe('certificationRows', () => {
  const photo = [{id: 1, workerUsername: 'Luna', createdAt: '2026-12-02T10:00:00', underReview: false}] as unknown as CertificationRequest[];
  const age = [{id: 1, workerUsername: 'Mira', createdAt: '2026-12-01T09:00:00', underReview: true}] as unknown as AgeVerificationRequest[];

  it('merges both kinds, oldest first, keeping the kind of each row', () => {
    const rows = certificationRows(photo, age, 'all');
    expect(rows.map(r => `${r.kind}:${r.username}`)).toEqual(['age:Mira', 'photo:Luna']);
    expect(rows[0].underReview).toBeTrue();
  });

  it('filters one kind', () => {
    expect(certificationRows(photo, age, 'photo').map(r => r.kind)).toEqual(['photo']);
    expect(certificationRows(photo, age, 'age').map(r => r.kind)).toEqual(['age']);
    expect(certificationRows([], [], 'all')).toEqual([]);
  });

  it('lists the images of a row: photo, or document front and back, selfie and profile photos', () => {
    const photoRow = certificationRows([{...photo[0], certificationPhotoUrl: '/admin/certification-photos/a/b.jpg'} as CertificationRequest], [], 'all')[0];
    expect(rowImages(photoRow)).toEqual(['/admin/certification-photos/a/b.jpg']);
    const ageRow = certificationRows([], [{...age[0], documentUrl: 'd', documentBackUrl: 'b', selfieUrl: 's', profilePhotoUrls: ['p1', 'p2']} as AgeVerificationRequest], 'all')[0];
    expect(rowImages(ageRow)).toEqual(['d', 'b', 's', 'p1', 'p2']);
    expect(referenceImages(ageRow)).toEqual(['d', 'b', 's']);
    expect(profileImages(ageRow)).toEqual(['p1', 'p2']);
  });

  it('shows the profile photos of a photo request after its certification photo', () => {
    const row = certificationRows([{...photo[0], certificationPhotoUrl: 'c', profilePhotoUrls: ['p1']} as CertificationRequest], [], 'all')[0];
    expect(referenceImages(row)).toEqual(['c']);
    expect(profileImages(row)).toEqual(['p1']);
    expect(rowImages(row)).toEqual(['c', 'p1']);
    // With a certified age: its selfie as reference, after the certification photo
    const withReference = certificationRows([{...photo[0], certificationPhotoUrl: 'c', ageReferenceUrl: 'r', profilePhotoUrls: ['p1']} as CertificationRequest], [], 'all')[0];
    expect(rowImages(withReference)).toEqual(['c', 'r', 'p1']);
    // Older answers without the field: only the certification photo
    expect(profileImages(certificationRows([{...photo[0], certificationPhotoUrl: 'c'} as CertificationRequest], [], 'all')[0])).toEqual([]);
  });
});
