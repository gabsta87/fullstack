package com.serv.services.worker;

import com.serv.database.entities.Photo;
import com.serv.common.PhotoType;
import com.serv.database.entities.VenusUser;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.PhotoRepository;
import com.serv.database.repositories.WorkerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/** Helpers shared by the services of the advertiser's own space ({@code /account/worker}). */
@Component
@RequiredArgsConstructor
public class WorkerAccounts {

    private final WorkerRepository workerRepository;
    private final PhotoRepository photoRepository;

    /** The logged-in worker, managed by the current transaction, with their photos. */
    public Worker loadWithPhotos(VenusUser user) {
        return workerRepository.findByIdWithPhotos(user.getId()).orElse((Worker) user);
    }

    /** The logged-in worker, managed by the current transaction (404 if the account is gone). */
    public Worker load(VenusUser user) {
        return workerRepository.findById(user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
    }

    /** Recomputes the "incomplete profile" flag after a change. */
    public void refreshCompleteness(Worker worker) {
        worker.setInvalid(!worker.hasCompleteProfile());
    }

    /** A photo the worker owns and that is part of the public gallery (never a certification photo). */
    public Optional<Photo> findOwnGalleryPhoto(Worker worker, UUID photoId) {
        return photoRepository.findById(photoId)
                .filter(p -> p.getWorker() != null && p.getWorker().getId().equals(worker.getId()))
                .filter(p -> p.getType() == PhotoType.GALLERY);
    }

    /** An enum value sent by the client (case ignored); null when blank, 400 when unknown. */
    public static <E extends Enum<E>> E parseEnum(Class<E> type, String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid value for " + type.getSimpleName() + ".");
        }
    }

    public static String blankToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
