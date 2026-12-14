package com.serv.controllers;

import com.serv.database.entities.Worker;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.worker.WorkerMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

/** The logged-in advertiser's published photos and videos ({@code /account/worker}). */
@RestController
@RequestMapping("/account/worker")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerMediaController {

    private final WorkerMediaService media;

    /** Media storage used and its limit, in bytes (shown on profile management). */
    @GetMapping("/storage")
    public WorkerMediaService.StorageUsageDTO getStorage(Worker worker) {
        return media.storage(worker);
    }

    @PostMapping("/media")
    public WorkerFullProfileDTO uploadMedia(@RequestParam("files") List<MultipartFile> files, Worker worker) {
        return media.upload(files, worker);
    }

    /** Every published photo and video, files included (certification photos stay). */
    @DeleteMapping("/media")
    public WorkerFullProfileDTO deleteAllMedia(Worker worker) {
        return media.deleteAll(worker);
    }

    @DeleteMapping("/photos/{photoId}")
    public ResponseEntity<WorkerFullProfileDTO> deletePhoto(@PathVariable UUID photoId, Worker worker) {
        return ResponseEntity.of(media.deletePhoto(photoId, worker));
    }

    @DeleteMapping("/videos/{videoId}")
    public ResponseEntity<WorkerFullProfileDTO> deleteVideo(@PathVariable UUID videoId, Worker worker) {
        return ResponseEntity.of(media.deleteVideo(videoId, worker));
    }

    /** The photo of the gallery card. */
    @PatchMapping("/photos/{photoId}/main")
    public ResponseEntity<WorkerFullProfileDTO> setMainPhoto(@PathVariable UUID photoId, Worker worker) {
        return ResponseEntity.of(media.setMainPhoto(photoId, worker));
    }

    /** Ordered list of photo ids: their new order in the gallery. */
    @PatchMapping("/photos/reorder")
    public WorkerFullProfileDTO reorderPhotos(@RequestBody List<String> orderedIds, Worker worker) {
        return media.reorderPhotos(orderedIds, worker);
    }
}
