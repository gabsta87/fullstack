package com.directory.api;

import com.directory.api.Requests.HideRequest;
import com.directory.api.Requests.PhoneAndAuthor;
import com.directory.api.Requests.RatingRequest;
import com.directory.api.Responses.LookupResult;
import com.directory.api.Responses.ModerationRating;
import com.directory.api.Responses.MyRating;
import com.directory.api.Responses.GroupBy;
import com.directory.api.Responses.GroupSort;
import com.directory.api.Responses.PageResult;
import com.directory.api.Responses.RatingGroup;
import com.directory.service.DirectoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;

import java.util.List;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Directory API, for the Venus backend only (header {@code X-Directory-Key}).
 * Phone hashes always travel in request bodies, never in URLs (which end up in access logs).
 */
@Validated
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DirectoryController {

    private final DirectoryService service;

    // ── Advertisers ──────────────────────────────────────────────────────────

    /** 201 for a new rating (Venus opens the author's access to the directory on it), 200 for a change. */
    @PutMapping("/ratings")
    public ResponseEntity<MyRating> rate(@Valid @RequestBody RatingRequest body) {
        DirectoryService.Saved saved = service.rate(body);
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK).body(saved.rating());
    }

    @PostMapping("/ratings/remove")
    public ResponseEntity<Void> remove(@Valid @RequestBody PhoneAndAuthor body) {
        service.remove(body.phoneHash(), body.authorRef());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/lookup")
    public LookupResult lookup(@Valid @RequestBody PhoneAndAuthor body) {
        return service.lookup(body.phoneHash(), body.authorRef());
    }

    // ── Moderation ───────────────────────────────────────────────────────────

    @GetMapping("/moderation/ratings")
    public PageResult<ModerationRating> search(
            @RequestParam(required = false) List<@Pattern(regexp = Requests.AUTHOR_REF) String> authorRef,
            @RequestParam(required = false) Long entryId,
            @RequestParam(required = false) Boolean hidden,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return service.search(authorRef, entryId, hidden, page, size);
    }

    /**
     * The same ratings grouped by author or by number (by=AUTHOR|NUMBER), with the same filters, sorted on one
     * column (sort=LAST|RATINGS|HIDDEN|AVERAGE, newest / highest first unless desc=false).
     */
    @GetMapping("/moderation/ratings/groups")
    public PageResult<RatingGroup> groups(@RequestParam GroupBy by,
                                          @RequestParam(required = false) Boolean hidden,
                                          @RequestParam(required = false) List<@Pattern(regexp = Requests.AUTHOR_REF) String> authorRef,
                                          @RequestParam(required = false) Long entryId,
                                          @RequestParam(defaultValue = "LAST") GroupSort sort,
                                          @RequestParam(defaultValue = "true") boolean desc,
                                          @RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "50") int size) {
        return service.groups(by, hidden, authorRef, entryId, sort, desc, page, size);
    }

    @PostMapping("/moderation/ratings/{ratingId}/hide")
    public ModerationRating hide(@PathVariable Long ratingId, @Valid @RequestBody(required = false) HideRequest body) {
        return service.hide(ratingId, body == null ? null : body.reason());
    }

    @PostMapping("/moderation/ratings/{ratingId}/unhide")
    public ModerationRating unhide(@PathVariable Long ratingId) {
        return service.unhide(ratingId);
    }

    @DeleteMapping("/moderation/ratings/{ratingId}")
    public ResponseEntity<Void> delete(@PathVariable Long ratingId) {
        service.delete(ratingId);
        return ResponseEntity.noContent().build();
    }

    /** Docker health check (no key needed, says nothing about the data). */
    @RestController
    static class Health {
        @GetMapping("/health")
        Map<String, String> health() {
            return Map.of("status", "UP");
        }
    }
}
