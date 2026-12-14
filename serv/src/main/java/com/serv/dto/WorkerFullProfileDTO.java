package com.serv.dto;

import com.serv.database.entities.Service;
import com.serv.database.entities.Worker;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.UUID;

public record WorkerFullProfileDTO(
        UUID         id,
        String       username,
        String       birthdate,
        GeographicZoneWithChildrenDTO geographicZone,
        String       bodyType,
        String       hairColor,
        String       eyeColor,
        String       email,
        String       role,
        List<Integer>servicesId,
        Boolean      available,
        Boolean      banned,
        Boolean      locked,
        Boolean      hidden,
        String       phone,
        String       shortDescription,
        String       description,
        String       mainThumbUrl,
        List<PhotoDTO> photos,
        List<VideoDTO> videos,
        String        certifiedAt,
        String        verificationCode,
        Boolean       isCertified,
        String        certificationExpiresAt,
        String        certificationRenewableFrom,
        CertificationRequestDTO certificationRequest,
        String        lastRefreshed,
        // When the profile turns unavailable without a refresh (past: it already is)
        String        inactiveFrom,
        List<SpokenLanguageDTO> spokenLanguages,
        List<CommentDTO> reviews,
        Boolean       ageCertified,
        // Birthdate read on the identity documents (the profile's birthdate, locked once certified)
        String        ageCertifiedBirthdate,
        // The age verification request (status, refusal reason), null if none was ever sent
        AgeVerificationStateDTO ageVerification,
        // What the profile shows: REAL (certified age, badge), CHOSEN (chosenAge, no badge) or HIDDEN
        String        ageDisplay,
        Integer       chosenAge,
        // The age shown to visitors (null: hidden)
        Integer       displayedAge,
        // The phone number was confirmed by SMS (required to publish)
        Boolean       phoneVerified,
        // A number waiting for its SMS code (the current phone stays until then), when the code ends,
        // and when another code can be asked for
        String        pendingPhone,
        String        phoneCodeExpiresAt,
        String        phoneResendAt,
        // Optional address shown on the profile (free text, precision chosen by the advertiser)
        String        address,
        // Presence calendar: the stays not over yet
        java.util.List<PresencePeriodDTO> presence
) {
    public record AgeVerificationStateDTO(String status, String comment, String sentAt) {
        static AgeVerificationStateDTO from(com.serv.database.entities.AgeVerification v) {
            if (v == null || v.getStatus() == null) return null;
            return new AgeVerificationStateDTO(v.getStatus().name(), v.getComment(),
                    v.getCreatedAt() != null ? v.getCreatedAt().toString() : null);
        }
    }

    public static WorkerFullProfileDTO from(Worker w) {
        String mainThumb = w.getMainPhoto() != null
                ? w.getMainPhoto().getMainThumbUrl() : null;

        return new WorkerFullProfileDTO(
                w.getId(),
                w.getUsername(),
                w.getBirthdate() != null ? w.getBirthdate().toString() : null,
                w.getGeographicZone() != null ? GeographicZoneWithChildrenDTO.from(w.getGeographicZone()) : null,
                w.getBodyType() != null ? w.getBodyType().name() : null,
                w.getHairColor() != null ? w.getHairColor().toString() : null,
                w.getEyeColor() != null ? w.getEyeColor().toString() : null,
                w.getEmail() != null ? w.getEmail().toString() : null,
                w.getRole().name(),
                w.getServices().stream().map(Service::getId).toList(),
                w.isAvailable(),
                w.isBanned(),
                w.isLocked(),
                w.isHidden(),
                w.getPhone(),
                w.getShortDescription(),
                w.getDescription(),
                mainThumb,
                w.getPhotos().stream()
                        .map(PhotoDTO::from)
                        .toList(),
                w.getVideos().stream()
                        .map(VideoDTO::from)
                        .toList(),
                w.getCertifiedAt() != null ? w.getCertifiedAt().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd")) : null,
                w.getVerificationCode(),
                w.isCertified(),
                w.getCertificationExpiresAt() != null ? w.getCertificationExpiresAt().toString() : null,
                w.getCertificationRenewableFrom() != null ? w.getCertificationRenewableFrom().toString() : null,
                w.getLastCertificationRequest() != null ?CertificationRequestDTO.from(w.getLastCertificationRequest()) : null,
                w.getLastRefreshed() != null ? w.getLastRefreshed().toString() : null,
                w.inactiveFrom() != null ? w.inactiveFrom().toString() : null,
                w.getSpokenLanguages().stream().map(SpokenLanguageDTO::from).toList(),
                w.getComments().stream().map(CommentDTO::from).toList(),
                w.isAgeCertified(),
                w.getAgeCertifiedBirthdate() != null ? w.getAgeCertifiedBirthdate().toString() : null,
                AgeVerificationStateDTO.from(w.getAgeVerification()),
                (w.getAgeDisplay() != null ? w.getAgeDisplay() : com.serv.common.AgeDisplay.REAL).name(),
                w.getChosenAge(),
                w.getDisplayedAge(),
                w.isPhoneVerified(),
                w.getPendingPhone(),
                w.getPendingPhone() != null && w.getPhoneCodeExpiresAt() != null ? w.getPhoneCodeExpiresAt().toString() : null,
                w.getPhoneCodeSentAt() != null
                        ? w.getPhoneCodeSentAt().plus(com.serv.services.worker.PhoneVerificationService.RESEND_DELAY).toString() : null,
                w.getAddress(),
                PresencePeriodDTO.upcoming(w)
        );
    }
}