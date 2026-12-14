package com.serv.controllers;

import com.serv.common.InputLimits;
import com.serv.database.entities.Worker;
import com.serv.dto.CommentDTO;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.requests.FlagComment;
import com.serv.requests.UpdateWorkerLanguage;
import com.serv.requests.UpdateWorkerProfile;
import com.serv.services.GalleryRefreshService;
import com.serv.services.worker.WorkerProfileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * The logged-in advertiser's profile ({@code /account/worker}): details, services, languages, availability and
 * visibility, gallery refresh, and the comments of the profile they flag. Media, certification and terms have their
 * own controllers ({@link WorkerMediaController}, {@link WorkerCertificationController}, {@link WorkerTermsController}).
 */
@RestController
@RequestMapping("/account/worker")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerProfileController {

    private final WorkerProfileService profiles;
    private final GalleryRefreshService galleryRefreshService;

    @GetMapping("/me")
    public WorkerFullProfileDTO getMe(Worker worker) {
        return profiles.me(worker);
    }

    /** Partial update, every field is validated before anything is changed. */
    @PatchMapping("/profile")
    public WorkerFullProfileDTO updateProfile(@Valid @RequestBody UpdateWorkerProfile req, Worker worker) {
        return profiles.update(req, worker);
    }

    @PatchMapping("/updateservices")
    public WorkerFullProfileDTO updateServices(@RequestBody List<Integer> services, Worker worker) {
        return profiles.updateServices(services, worker);
    }

    @PostMapping("/spoken-languages")
    public WorkerFullProfileDTO updateSpokenLanguages(@RequestBody @Valid UpdateWorkerLanguage request, Worker worker) {
        return profiles.updateSpokenLanguages(request, worker);
    }

    @PatchMapping("/availability")
    public WorkerFullProfileDTO setAvailability(@RequestBody Map<String, Boolean> body, Worker worker) {
        return profiles.setAvailability(body == null ? null : body.get("available"), worker);
    }

    @PatchMapping("/visibility")
    public WorkerFullProfileDTO setVisibility(@RequestBody Map<String, Boolean> body, Worker worker) {
        return profiles.setHidden(body == null ? null : body.get("hidden"), worker);
    }

    /** Refreshes used over the last 24 hours, and when the next one is possible (null: now). */
    @GetMapping("/refresh")
    public GalleryRefreshService.Status getRefresh(Worker worker) {
        return galleryRefreshService.status(worker.getId());
    }

    /** Short message of the gallery card, sent with a refresh (optional body). */
    public record RefreshRequest(@Size(max = InputLimits.SHORT_DESCRIPTION_MAX) String shortDescription) {}

    /** Back to the top of the gallery; 429 (with the same status) once the daily refreshes are used. */
    @PostMapping("/refresh")
    public ResponseEntity<GalleryRefreshService.Status> refresh(@Valid @RequestBody(required = false) RefreshRequest body,
                                                                Worker worker) {
        var result = galleryRefreshService.refresh(worker.getId(), body == null ? null : body.shortDescription());
        return ResponseEntity.status(result.done() ? HttpStatus.OK : HttpStatus.TOO_MANY_REQUESTS).body(result.status());
    }

    /** Flags a comment of the own profile: hidden from the public until an admin decides. */
    @PutMapping("/comments/{commentId}/flag")
    public CommentDTO flagComment(@PathVariable Long commentId, @Valid @RequestBody(required = false) FlagComment body,
                                  Worker worker) {
        return profiles.flagComment(commentId, body == null ? null : body.reason(), worker);
    }
}
