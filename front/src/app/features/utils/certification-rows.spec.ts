import {certificationRows} from './certification-rows';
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
});
