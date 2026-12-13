package com.serv.dto;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.CertificationRequest;
import com.serv.database.entities.Photo;
import com.serv.database.entities.Worker;

import java.time.LocalDateTime;
import java.util.List;

public record CertificationRequestDTO(
        Long id,
        String workerId,
        String workerUsername,
        String verificationCode,
        String certificationPhotoUrl,
        CertificationStatus status,
        boolean underReview,
        LocalDateTime createdAt,
        LocalDateTime processedAt,
        LocalDateTime lockedAt,
        String comment,
        // Current photos of the profile (admin list only, to compare with the certification photo); empty elsewhere
        List<String> profilePhotoUrls,
        // The advertiser's email (admin list only); null elsewhere
        String workerEmail,
        // Reference for the photo certification (admin list only): the selfie with the identity document of the
        // certified age, to check that the person is the same; null elsewhere or when the age is not certified
        String ageReferenceUrl
) {
    public static CertificationRequestDTO from(CertificationRequest req) {
        return of(req, List.of(), null, null);
    }

    /** For the admins' list of pending requests: with the profile photos (to be called inside a transaction). */
    public static CertificationRequestDTO forReview(CertificationRequest req) {
        Worker w = req.getWorker();
        var age = w.getAgeVerification();
        String reference = age != null && age.getStatus() == com.serv.common.CertificationStatus.CERTIFIED ? age.getSelfieUrl() : null;
        return of(req, w.getPhotos() == null ? List.of() : w.getPhotos().stream().map(Photo::getUrl).toList(),
                w.getEmail() != null ? w.getEmail().getValue() : null, reference);
    }

    private static CertificationRequestDTO of(CertificationRequest req, List<String> profilePhotoUrls, String workerEmail,
                                              String ageReferenceUrl) {
        return new CertificationRequestDTO(
                req.getId(),
                req.getWorker().getId().toString(),
                req.getWorker().getUsername(),
                req.getVerificationCode(),
                req.getCertificationPhoto() != null ? req.getCertificationPhoto().getUrl() : null,
                req.getStatus(),
                req.isUnderReview(),
                req.getCreatedAt(),
                req.getProcessedAt(),
                req.getLockedAt(),
                req.getComment(),
                profilePhotoUrls,
                workerEmail,
                ageReferenceUrl
        );
    }
}