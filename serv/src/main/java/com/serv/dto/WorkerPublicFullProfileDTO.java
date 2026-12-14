package com.serv.dto;

import com.serv.database.entities.Service;
import com.serv.database.entities.Worker;
import com.serv.database.entities.WorkerLanguage;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record WorkerPublicFullProfileDTO(
        UUID              id,
        String            username,
        String            role,
        GeographicZoneWithChildrenDTO geographicZone,
        String            bodyType,
        String            eyeColor,
        String            hairColor,
        Boolean           available,
        Boolean           banned,
        Boolean           locked,
        List<Integer>     servicesId,
        String            phone,
        String            shortDescription,
        String            description,
        String            mainThumbUrl,
        Integer           age,
        List<PhotoDTO>    photos,
        List<VideoDTO>    videos,
        List<String>      languages,
        String            certifiedAt,
        // Certification valid today (an expired one is not shown as certified)
        Boolean           isCertified,
        List<CommentDTO>  comments,
        List<SpokenLanguageDTO> spokenLanguages,
        String            lastRefreshed,
        // Age checked by an admin on an identity document
        Boolean           ageCertified,
        // Optional address chosen by the advertiser (a street, a district or a full address)
        String            address,
        // Presence calendar (a forecast): the stays not over yet, empty when the advertiser set none
        List<PresencePeriodDTO> presence
) {
    /** As seen by anyone: flagged comments are left out. */
    public static WorkerPublicFullProfileDTO from(Worker w) {
        return from(w, c -> !c.isFlagged());
    }

    /** @param shownComments which comments the viewer may see (flagged ones: their author, the advertiser, admins) */
    public static WorkerPublicFullProfileDTO from(Worker w, java.util.function.Predicate<com.serv.database.entities.Comment> shownComments) {
        String mainThumb = w.getMainPhoto() != null
                ? w.getMainPhoto().getMainThumbUrl() : null;

        return new WorkerPublicFullProfileDTO(
                w.getId(),
                w.getUsername(),
                w.getRole().name(),
                // The city of the stay under way (presence calendar), otherwise the profile's zone
                GeographicZoneWithChildrenDTO.from(w.getShownZone()),
                w.getBodyType() != null ? w.getBodyType().name() : null,
                w.getEyeColor() != null ? w.getEyeColor().name() : null,
                w.getHairColor() != null ? w.getHairColor().name() : null,
                w.isAvailableNow(),
                w.isBanned(),
                w.isLocked(),
                w.getServices().stream().map(Service::getId).toList(),
                w.getPhone(),
                w.getShortDescription(),
                w.getDescription(),
                mainThumb,
                w.getDisplayedAge(),
                w.getPhotos() != null ? w.getPhotos().stream().map(PhotoDTO::from).toList() : List.of(),
                w.getVideos() != null ? w.getVideos().stream().filter(com.serv.database.entities.Video::isReady).map(VideoDTO::from).toList() : List.of(),
                w.getSpokenLanguages().stream().map(WorkerLanguage::toString).toList(),
                w.getCertifiedAt() != null ? w.getCertifiedAt().toString() : null,
                w.isCertified(),
                w.getComments() != null ? w.getComments().stream().filter(shownComments).map(CommentDTO::from).toList() : List.of(),
                w.getSpokenLanguages().stream()
                        .map(SpokenLanguageDTO::from)
                        .sorted(Comparator.comparingInt(SpokenLanguageDTO::level).reversed())
                        .toList(),
                w.getLastRefreshed() != null ? w.getLastRefreshed().toString() : null,
                w.isAgeBadgeShown(),
                w.getAddress(),
                PresencePeriodDTO.upcoming(w)
        );
    }
}
