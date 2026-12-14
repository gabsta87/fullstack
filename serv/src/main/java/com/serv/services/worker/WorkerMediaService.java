package com.serv.services.worker;

import com.serv.common.*;
import com.serv.database.entities.*;
import com.serv.database.repositories.CertificationRequestRepository;
import com.serv.database.repositories.PhotoRepository;
import com.serv.database.repositories.VideoRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.MediaStorageService;
import com.serv.services.SettingsService;
import com.serv.services.SseStreamService;
import com.serv.services.video.VideoProcessingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.*;

/** The advertiser's published photos and videos: upload, deletion, main photo, order, storage used. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WorkerMediaService {

    public static final int MAX_FILES_PER_UPLOAD = 10;
    public static final int MAX_PHOTOS_REORDER = 200;

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final PhotoRepository photoRepository;
    private final VideoRepository videoRepository;
    private final CertificationRequestRepository certificationRequestRepository;
    private final MediaStorageService mediaStorageService;
    private final SettingsService settingsService;
    private final SseStreamService sseStreamService;
    private final VideoProcessingService videoProcessingService;

    /** Media storage used by the worker and their limit, in bytes. */
    public record StorageUsageDTO(long usedBytes, long maxBytes) {}

    @Transactional(readOnly = true)
    public StorageUsageDTO storage(Worker worker) {
        return new StorageUsageDTO(mediaStorageService.usedBytes(worker.getId()),
                worker.getMaxStorageBytes(settingsService.storageLimitBytes()));
    }

    /**
     * Stores images and videos (videos are re-encoded in the background after the commit). New media end the photo
     * certification: it no longer proves the photos.
     */
    public WorkerFullProfileDTO upload(List<MultipartFile> files, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);

        if (files == null || files.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file provided.");
        }
        if (files.size() > MAX_FILES_PER_UPLOAD) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most " + MAX_FILES_PER_UPLOAD + " files per upload.");
        }
        long incoming = files.stream().mapToLong(MultipartFile::getSize).sum();
        long used = mediaStorageService.usedBytes(worker.getId());
        long limit = worker.getMaxStorageBytes(settingsService.storageLimitBytes());
        if (used + incoming > limit) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "Storage limit reached: " + (limit / (1024 * 1024)) + " MB.");
        }
        for (MultipartFile file : files) {
            String contentType = file.getContentType();
            if (contentType == null || !(contentType.startsWith("image/") || contentType.startsWith("video/"))) {
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only images and videos are accepted.");
            }
        }

        boolean mediaAdded = false;
        List<UUID> videosToProcess = new ArrayList<>();
        for (MultipartFile file : files) {
            try {
                if (file.getContentType().startsWith("image/")) {
                    Photo photo = mediaStorageService.savePhoto(file, worker);
                    photo.setSortOrder(worker.getPhotos().size());
                    if (worker.getMainPhoto() == null) worker.setMainPhoto(photo);
                    worker.addPhoto(photo);
                    photoRepository.save(photo);
                } else {
                    Video video = mediaStorageService.saveVideo(file, worker);
                    video.setSortOrder(worker.getVideos().size());
                    worker.addVideo(video);
                    videosToProcess.add(videoRepository.save(video).getId());
                }
                mediaAdded = true;
            } catch (IllegalArgumentException e) {
                // Invalid file: reject the request (files already stored are kept, they are valid).
                log.warn("SECURITY upload refused for worker {}: {}", worker.getId(), e.getMessage());
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
            } catch (IOException e) {
                log.error("Could not store media of worker {}", worker.getId(), e);
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not store the file.");
            }
        }

        if (mediaAdded) {
            worker.clearCertification();
            CertificationRequest lastRequest = worker.getLastCertificationRequest();
            if (lastRequest != null) certificationRequestRepository.save(lastRequest);
        }
        accounts.refreshCompleteness(worker);

        Worker saved = workerRepository.save(worker);
        videosToProcess.forEach(videoProcessingService::enqueue); // re-encoded in the background, after the commit
        if (mediaAdded) {
            sseStreamService.emitEvent(saved.getId(), "account-update", WorkerFullProfileDTO.from(saved));
        }
        return WorkerFullProfileDTO.from(saved);
    }

    /** Deletes one of the worker's photos (empty: not theirs); the next one becomes the main photo if needed. */
    public Optional<WorkerFullProfileDTO> deletePhoto(UUID photoId, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        Photo photo = photoRepository.findById(photoId).orElse(null);
        if (photo == null || photo.getWorker() == null || !photo.getWorker().getId().equals(worker.getId())) {
            return Optional.empty();
        }
        mediaStorageService.deletePhotoFiles(worker.getId(), photo);
        if (worker.getMainPhoto() != null && worker.getMainPhoto().getId().equals(photoId)) {
            worker.setMainPhoto(worker.getPhotos().stream().filter(p -> !p.getId().equals(photoId)).findFirst().orElse(null));
        }
        worker.removePhoto(photo);
        accounts.refreshCompleteness(worker);
        return Optional.of(WorkerFullProfileDTO.from(workerRepository.save(worker)));
    }

    /**
     * Every published photo and video of the advertiser, files included (the account itself is never deleted: its
     * identity documents are kept). Certification photos are not published, they stay.
     */
    public WorkerFullProfileDTO deleteAll(Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        List<Photo> photos = worker.getPhotos().stream().filter(p -> p.getType() == PhotoType.GALLERY).toList();
        List<Video> videos = List.copyOf(worker.getVideos());
        for (Photo photo : photos) {
            mediaStorageService.deletePhotoFiles(worker.getId(), photo);
            worker.removePhoto(photo);
        }
        for (Video video : videos) {
            mediaStorageService.deleteVideo(worker.getId(), video);
            worker.removeVideo(video);
        }
        worker.setMainPhoto(null);
        accounts.refreshCompleteness(worker);
        Worker saved = workerRepository.save(worker);
        log.info("Worker {} deleted all their media ({} photos, {} videos)", worker.getId(), photos.size(), videos.size());
        return WorkerFullProfileDTO.from(saved);
    }

    /** Deletes one of the worker's videos (empty: not theirs). */
    public Optional<WorkerFullProfileDTO> deleteVideo(UUID videoId, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        Video video = videoRepository.findById(videoId).orElse(null);
        if (video == null || video.getWorker() == null || !video.getWorker().getId().equals(worker.getId())) {
            return Optional.empty();
        }
        mediaStorageService.deleteVideo(worker.getId(), video);
        worker.removeVideo(video);
        accounts.refreshCompleteness(worker);
        return Optional.of(WorkerFullProfileDTO.from(workerRepository.save(worker)));
    }

    /** The photo of the gallery card (empty: not one of the worker's gallery photos). */
    public Optional<WorkerFullProfileDTO> setMainPhoto(UUID photoId, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        Photo photo = accounts.findOwnGalleryPhoto(worker, photoId).orElse(null);
        if (photo == null) return Optional.empty();
        worker.setMainPhoto(photo);
        accounts.refreshCompleteness(worker);
        return Optional.of(WorkerFullProfileDTO.from(workerRepository.save(worker)));
    }

    /** New order of the gallery photos (ids, each once; 400 for an unknown photo). */
    public WorkerFullProfileDTO reorderPhotos(List<String> orderedIds, Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        if (orderedIds == null || orderedIds.size() > MAX_PHOTOS_REORDER || new HashSet<>(orderedIds).size() != orderedIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid photo list.");
        }
        List<Photo> ordered = new ArrayList<>();
        for (String rawId : orderedIds) {
            UUID id = UUID.fromString(rawId); // IllegalArgumentException -> 400
            ordered.add(accounts.findOwnGalleryPhoto(worker, id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown photo.")));
        }
        for (int i = 0; i < ordered.size(); i++) {
            ordered.get(i).setSortOrder(i);
            photoRepository.save(ordered.get(i));
        }
        accounts.refreshCompleteness(worker);
        return WorkerFullProfileDTO.from(workerRepository.save(worker));
    }
}
