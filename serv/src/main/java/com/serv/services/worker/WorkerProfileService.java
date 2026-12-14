package com.serv.services.worker;

import com.serv.common.AgeDisplay;
import com.serv.common.InputLimits;
import com.serv.common.PhoneNumbers;
import com.serv.common.*;
import com.serv.database.entities.*;
import com.serv.database.repositories.CommentRepository;
import com.serv.database.repositories.GeographicZoneRepository;
import com.serv.database.repositories.ServiceRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.CommentDTO;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.requests.UpdateWorkerLanguage;
import com.serv.requests.UpdateWorkerProfile;
import com.serv.services.AvailabilityAlertService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static com.serv.services.worker.WorkerAccounts.blankToNull;
import static com.serv.services.worker.WorkerAccounts.parseEnum;

/**
 * The advertiser's profile: details, services, spoken languages, availability and visibility, and the comments of
 * their profile they flag for moderation.
 */
@Slf4j
@org.springframework.stereotype.Service
@RequiredArgsConstructor
@Transactional
public class WorkerProfileService {

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final ServiceRepository serviceRepository;
    private final GeographicZoneRepository geographicZoneRepository;
    private final CommentRepository commentRepository;
    private final SseStreamService sseStreamService;
    private final AvailabilityAlertService availabilityAlertService;

    @Transactional(readOnly = true)
    public WorkerFullProfileDTO me(Worker user) {
        // Mapped within the session: the lazy collections load here (batched by @BatchSize)
        return WorkerFullProfileDTO.from(accounts.load(user));
    }

    /** Partial update: every field is validated before anything is changed. */
    public WorkerFullProfileDTO update(UpdateWorkerProfile req, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);

        // 1. Validate and resolve everything first: an invalid field must not leave a half-updated profile.
        // Phone: changed only with a code received by SMS (PhoneVerificationService); the same number is accepted
        // (the page may send the whole form back)
        if (req.phone() != null) {
            String phone = req.phone().isBlank() ? null : PhoneNumbers.normalize(req.phone())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid phone number."));
            if (!Objects.equals(phone, worker.getPhone())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The phone number is changed with a code received by SMS.");
            }
        }
        BodyType bodyType = parseEnum(BodyType.class, req.bodyType());
        EyeColor eyeColor = parseEnum(EyeColor.class, req.eyeColor());
        HairColor hairColor = parseEnum(HairColor.class, req.hairColor());

        GeographicZone zone = null;
        if (req.geographicZoneId() != null && req.geographicZoneId() != -1) {
            zone = geographicZoneRepository.findById(req.geographicZoneId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown geographic zone."));
        }

        Photo mainPhoto = null;
        if (req.mainPhotoId() != null) {
            mainPhoto = accounts.findOwnGalleryPhoto(worker, req.mainPhotoId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Photo not found."));
        }

        List<Service> services = null;
        if (req.services() != null) {
            services = new ArrayList<>();
            for (String name : new LinkedHashSet<>(req.services())) {
                services.add(serviceRepository.findByName(name)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown service.")));
            }
        }

        AgeDisplay ageDisplay = parseEnum(AgeDisplay.class, req.ageDisplay());
        Integer chosenAge = req.chosenAge() != null ? req.chosenAge() : worker.getChosenAge();
        if (ageDisplay == AgeDisplay.CHOSEN && chosenAge == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A chosen age is required.");
        }

        boolean wasMinor = worker.isMinor();
        if (req.birthdate() != null) {
            // The birthdate is the one read on the identity documents once certified: another age is shown with
            // the "chosen age" display instead
            LocalDate asked = Worker.parseBirthdate(req.birthdate()); // IllegalArgumentException -> 400
            if (worker.hasAgeCertificationOnRecord() && !Objects.equals(asked, worker.getBirthdate())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The birthdate is certified and cannot be changed.");
            }
            worker.setBirthdate(asked);
        }
        if (ageDisplay != null) worker.setAgeDisplay(ageDisplay);
        if (req.chosenAge() != null) worker.setChosenAge(req.chosenAge());

        // 2. Apply.
        if (req.geographicZoneId() != null) worker.setGeographicZone(zone);
        if (req.description() != null) worker.setDescription(blankToNull(req.description()));
        if (req.username() != null) worker.setUsername(blankToNull(req.username()));
        if (req.shortDescription() != null) worker.setShortDescription(blankToNull(req.shortDescription()));
        if (req.address() != null) worker.setAddress(blankToNull(req.address()));
        if (req.bodyType() != null) worker.setBodyType(bodyType);
        if (req.eyeColor() != null) worker.setEyeColor(eyeColor);
        if (req.hairColor() != null) worker.setHairColor(hairColor);
        if (mainPhoto != null) worker.setMainPhoto(mainPhoto);
        if (services != null) worker.setServices(services);

        // A birthdate under 18 hides the profile (MINOR issue) but does not lock the account: a typing mistake
        // must stay correctable. The admins see it in their pending counts.
        boolean isMinor = worker.isMinor();
        if (isMinor && !wasMinor) {
            log.warn("SECURITY worker {} declared an age under 18: profile hidden, admins notified", worker.getId());
        } else if (wasMinor && !isMinor) {
            log.info("Worker {} corrected a birthdate under 18", worker.getId());
        }

        accounts.refreshCompleteness(worker);
        Worker saved = workerRepository.save(worker);
        if (isMinor != wasMinor) sseStreamService.broadcastAdminEvent("USERS_UPDATED", saved.getId()); // pending counts
        return WorkerFullProfileDTO.from(saved);
    }

    /** Replaces the services by ids (400 for an invalid list or an unknown id). */
    public WorkerFullProfileDTO updateServices(List<Integer> ids, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        if (ids == null || ids.size() > InputLimits.LIST_MAX || ids.contains(null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid services list.");
        }
        List<Service> services = new ArrayList<>();
        for (Integer id : new LinkedHashSet<>(ids)) {
            services.add(serviceRepository.findById(id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown service.")));
        }
        worker.setServices(services);
        accounts.refreshCompleteness(worker);
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    public WorkerFullProfileDTO updateSpokenLanguages(UpdateWorkerLanguage request, Worker user) {
        Worker worker = accounts.load(user);
        Set<WorkerLanguage> languages = request.languages().stream()
                .map(dto -> new WorkerLanguage(dto.language(), dto.level()))
                .collect(Collectors.toSet());
        worker.setSpokenLanguages(languages);
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    /** Available or not; visitors waiting for this profile are told once it is back and public. */
    public WorkerFullProfileDTO setAvailability(Boolean available, Worker user) {
        if (available == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Field 'available' is required.");
        }
        Worker worker = accounts.loadWithPhotos(user);
        boolean wasAvailable = worker.isAvailableNow();
        worker.setAvailable(available);
        if (available) accounts.refreshCompleteness(worker);

        Worker saved = workerRepository.save(worker);
        if (!wasAvailable && saved.isAvailableNow() && saved.isValid()) {
            availabilityAlertService.onBackOnline(saved); // emails sent after the commit
        }
        return WorkerFullProfileDTO.from(saved);
    }

    public WorkerFullProfileDTO setHidden(Boolean hidden, Worker user) {
        if (hidden == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Field 'hidden' is required.");
        }
        Worker worker = accounts.loadWithPhotos(user);
        worker.setHidden(hidden);
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }

    /**
     * Flags a comment of the advertiser's own profile: hidden from the public at once, until an admin deletes or
     * restores it. Idempotent; 409 when an admin already restored it (until its author edits it).
     */
    public CommentDTO flagComment(Long commentId, String rawReason, Worker user) {
        Comment comment = commentRepository.findById(commentId)
                .filter(c -> c.getWorker() != null && c.getWorker().getId().equals(user.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));
        if (comment.isFlagged()) {
            return CommentDTO.from(comment);
        }
        if (comment.isModerationCleared()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An admin already kept this comment.");
        }
        comment.setFlaggedAt(Instant.now());
        comment.setFlagReason(rawReason == null || rawReason.isBlank() ? null : rawReason.strip());
        Worker worker = comment.getWorker();
        worker.setCommentsFlagged(worker.getCommentsFlagged() + 1);
        commentRepository.save(comment);
        workerRepository.save(worker);
        log.info("Worker {} flagged comment {}", worker.getId(), comment.getId());
        sseStreamService.broadcastAdminEvent("COMMENT_UPDATED", comment.getId());
        return CommentDTO.from(comment);
    }
}
