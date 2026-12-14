package com.serv.services.worker;

import com.serv.common.*;
import com.serv.database.entities.*;
import com.serv.database.repositories.CertificationRequestRepository;
import com.serv.database.repositories.PhotoRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.MediaStorageService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.UUID;

/**
 * The advertiser's photo certification: the code to hold on the photo, then the photo itself (reviewed by the
 * admins). The age certification has its own service ({@code AgeVerificationService}).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class WorkerCertificationService {

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final PhotoRepository photoRepository;
    private final CertificationRequestRepository certificationRequestRepository;
    private final MediaStorageService mediaStorageService;
    private final SseStreamService sseStreamService;

    /** Starts (or restarts, for a renewal) a request: gives the code to hold on the photo. */
    public WorkerFullProfileDTO request(Worker user) {
        Worker worker = accounts.loadWithPhotos(user);
        rejectIfInProgress(worker);

        String verificationCode = worker.getVerificationCode();
        if (verificationCode == null || verificationCode.isEmpty()) {
            verificationCode = UUID.randomUUID().toString().substring(0, 5).toUpperCase();
            worker.setVerificationCode(verificationCode);
        }

        final Worker owner = worker;
        CertificationRequest request = certificationRequestRepository.findByWorker(worker)
                .orElseGet(() -> new CertificationRequest(owner));
        // The code to hold on the photo: the one the admins compare it with (a renewal gets a new one)
        request.setVerificationCode(verificationCode);

        // A renewal starts over from the photo step; the current certification stays valid meanwhile
        if (request.getStatus() == null || request.getStatus() == CertificationStatus.NOT_CERTIFIED
                || request.getStatus() == CertificationStatus.CERTIFIED
                || request.getStatus() == CertificationStatus.PENDING_APPROVAL && request.getCertificationPhoto() == null) {
            request.setStatus(CertificationStatus.PENDING_PHOTO);
        }
        request = certificationRequestRepository.save(request);
        worker.setLastCertificationRequest(request);
        worker = workerRepository.save(worker);

        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", worker.getId());
        return WorkerFullProfileDTO.from(worker);
    }

    /**
     * Stores the certification photo and sends the request to the admins.
     *
     * @throws IllegalArgumentException the file is not a valid image
     * @throws IOException              the file could not be stored
     */
    public WorkerFullProfileDTO uploadPhoto(MultipartFile file, Worker user) throws IOException {
        final Worker worker = accounts.loadWithPhotos(user);
        rejectIfInProgress(worker);

        Photo certificationPhoto = mediaStorageService.saveCertificationPhoto(file, worker);
        certificationPhoto.setType(PhotoType.CERTIFICATION);
        photoRepository.save(certificationPhoto);

        CertificationRequest request = certificationRequestRepository.findByWorker(worker)
                .orElseGet(() -> new CertificationRequest(worker));
        request.setStatus(CertificationStatus.PENDING_APPROVAL);
        request.setCertificationPhoto(certificationPhoto);
        if (worker.getVerificationCode() != null) request.setVerificationCode(worker.getVerificationCode());

        CertificationRequest saved = certificationRequestRepository.save(request);
        worker.setLastCertificationRequest(saved);
        Worker savedWorker = workerRepository.save(worker);

        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", saved.getId());
        return WorkerFullProfileDTO.from(savedWorker);
    }

    private void rejectIfInProgress(Worker worker) {
        if (!worker.canRequestCertification()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Profile already certified; renewal opens later.");
        }
        CertificationRequest last = worker.getLastCertificationRequest();
        if (last != null && last.getStatus() == CertificationStatus.PENDING_APPROVAL && last.isUnderReview()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Certification is being reviewed.");
        }
    }
}
