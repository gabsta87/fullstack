package com.serv.dto;

import com.serv.database.entities.AgeVerification;
import com.serv.database.entities.Photo;
import com.serv.database.entities.Worker;

import java.util.List;

/** What an admin sees to decide: the three images, the declared birthdate and the profile photos to compare with. */
public record AgeVerificationDTO(Long id, String workerId, String workerUsername, String workerEmail, String declaredBirthdate,
                                 String documentUrl, String documentBackUrl, String selfieUrl, List<String> profilePhotoUrls,
                                 String createdAt, boolean underReview, String lockedByAdminId) {
    public static AgeVerificationDTO from(AgeVerification v) {
        Worker w = v.getWorker();
        return new AgeVerificationDTO(v.getId(), w.getId().toString(), w.getUsername(),
                w.getEmail() != null ? w.getEmail().getValue() : null,
                w.getBirthdate() != null ? w.getBirthdate().toString() : null,
                v.getDocumentUrl(), v.getDocumentBackUrl(), v.getSelfieUrl(),
                w.getPhotos() == null ? List.of() : w.getPhotos().stream().map(Photo::getUrl).toList(),
                v.getCreatedAt() != null ? v.getCreatedAt().toString() : null,
                v.isUnderReview(),
                v.getLockedByAdmin() != null ? v.getLockedByAdmin().getId().toString() : null);
    }
}

