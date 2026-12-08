package com.serv.services;

import com.serv.database.entities.Worker;
import com.serv.database.repositories.WorkerRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Refresh: the advertiser puts their profile back at the top of the gallery (galleryPositionPriority = highest + 1),
 * at most {@link #PER_DAY} times over the last 24 hours (sliding window, no time zone). Nothing is scheduled:
 * older refresh times are dropped when the next one is counted. A refresh also keeps the profile active
 * (see {@link Worker#isInactive()}) and carries the short message of the gallery card.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GalleryRefreshService {

    public static final int PER_DAY = 4;
    static final Duration WINDOW = Duration.ofHours(24);

    private final WorkerRepository workerRepository;
    private final AvailabilityAlertService availabilityAlertService;

    /** @param nextAvailableAt when a refresh is possible again, null if it is now */
    public record Status(int used, int max, Instant nextAvailableAt) {}

    /** @param done false when the limit is reached (nothing changed) */
    public record Result(boolean done, Status status) {}

    @Transactional(readOnly = true)
    public Status status(UUID workerId) {
        Worker worker = workerRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        return statusOf(recent(worker.getGalleryRefreshes(), Instant.now()));
    }

    /**
     * @param shortDescription the short message shown on the gallery card, saved with the refresh (null: unchanged,
     *                         blank: removed). Nothing is saved when the daily refreshes are used up.
     */
    @Transactional
    public Result refresh(UUID workerId, String shortDescription) {
        // Locked: two simultaneous refreshes cannot both pass the count
        Worker worker = workerRepository.findForUpdate(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        Instant now = Instant.now();
        List<Instant> times = worker.getGalleryRefreshes();
        times.removeIf(t -> !t.isAfter(now.minus(WINDOW)));
        if (times.size() >= PER_DAY) {
            return new Result(false, statusOf(times));
        }
        boolean wasAvailable = worker.isAvailableNow();
        Integer highest = workerRepository.findMaxGalleryPositionPriority();
        worker.setGalleryPositionPriority((highest == null ? 0 : highest) + 1);
        times.add(now);
        worker.setLastRefreshed(now);
        if (shortDescription != null) {
            worker.setShortDescription(shortDescription.isBlank() ? null : shortDescription.strip());
        }
        // An inactive profile is available again: visitors waiting for it are told (emails sent after the commit)
        if (!wasAvailable && worker.isAvailableNow() && worker.isValid()) {
            availabilityAlertService.onBackOnline(worker);
        }
        log.info("Worker {} refreshed their gallery position ({}/{} in 24 h)", worker.getId(), times.size(), PER_DAY);
        return new Result(true, statusOf(times));
    }

    private static List<Instant> recent(List<Instant> times, Instant now) {
        return times.stream().filter(t -> t.isAfter(now.minus(WINDOW))).toList();
    }

    private static Status statusOf(List<Instant> recent) {
        Instant next = recent.size() < PER_DAY ? null
                : recent.stream().min(Comparator.naturalOrder()).orElseThrow().plus(WINDOW);
        return new Status(recent.size(), PER_DAY, next);
    }
}
