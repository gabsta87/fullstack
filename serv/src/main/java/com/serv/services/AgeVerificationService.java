package com.serv.services;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.Admin;
import com.serv.database.entities.AgeVerification;
import com.serv.database.entities.IdentityDocument;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.AgeVerificationRepository;
import com.serv.database.repositories.IdentityDocumentRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.AgeVerificationDTO;
import com.serv.dto.IdentityDocumentDTO;
import com.serv.dto.WorkerFullProfileDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Age certification: the advertiser sends the identity document (front and back) and a selfie holding it; an admin
 * compares them with the profile, reads the birthdate on the document and decides. Required to publish the profile.
 * Every sending is kept (legal obligation, see {@link IdentityDocument}). A certified age does not expire and locks
 * the birthdate.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgeVerificationService {

    public static final String EVENT = "AGE_CERTIFICATION_UPDATED";
    /** A review left open this long goes back to the queue (as for the photo certifications). */
    static final Duration LOCK_TIMEOUT = Duration.ofMinutes(10);

    private final AgeVerificationRepository repository;
    private final WorkerRepository workerRepository;
    private final MediaStorageService storage;
    private final SseStreamService sse;
    private final AdminAuditService audit;
    private final IdentityDocumentRepository documents;

    /** The advertiser sends (or sends again after a refusal) the document's front and back and the selfie. */
    @Transactional
    public WorkerFullProfileDTO submit(UUID workerId, MultipartFile front, MultipartFile back, MultipartFile selfie)
            throws IOException {
        Worker worker = workerRepository.findById(workerId).orElseThrow();
        if (worker.isAgeCertified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Age already certified.");
        }
        AgeVerification v = repository.findByWorkerId(workerId).orElseGet(() -> new AgeVerification(worker));
        if (v.getStatus() == CertificationStatus.PENDING_APPROVAL && v.isUnderReview() && !lockExpired(v)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Age verification is being reviewed.");
        }
        List<String> saved = new java.util.ArrayList<>();
        try {
            for (MultipartFile file : List.of(front, back, selfie)) {
                saved.add(storage.saveAgeDocument(file, workerId)); // IllegalArgumentException -> 400
            }
        } catch (IOException | RuntimeException e) {
            saved.forEach(url -> storage.deleteAgeDocument(workerId, url));
            throw e;
        }
        LocalDateTime now = LocalDateTime.now();
        v.submit(saved.get(0), saved.get(1), saved.get(2));
        repository.save(v);
        // A previous sending still waiting (sent again before any decision) is kept, as replaced
        documents.findFirstByWorkerIdOrderBySubmittedAtDesc(workerId)
                .filter(d -> d.getStatus() == CertificationStatus.PENDING_APPROVAL)
                .ifPresent(d -> d.setStatus(CertificationStatus.NOT_CERTIFIED));
        documents.save(new IdentityDocument(worker, saved.get(0), saved.get(1), saved.get(2), now));
        worker.setAgeVerification(v);
        afterCommit(() -> sse.broadcastAdminEvent(EVENT, v.getId()));
        log.info("Age verification sent by worker {}", workerId);
        return WorkerFullProfileDTO.from(worker);
    }

    /** The queue, oldest first; reviews left open too long are released on the way. */
    @Transactional
    public List<AgeVerificationDTO> pending() {
        List<AgeVerification> list = repository.findByStatusOrderByCreatedAtAsc(CertificationStatus.PENDING_APPROVAL);
        list.stream().filter(this::lockExpired).forEach(AgeVerification::release);
        return list.stream().map(AgeVerificationDTO::from).toList();
    }

    @Transactional
    public AgeVerificationDTO lock(Long id, Admin admin) {
        AgeVerification v = pendingOrThrow(id);
        if (v.isUnderReview() && !lockExpired(v) && !v.getLockedByAdmin().getId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already being reviewed by another admin.");
        }
        v.setLockedByAdmin(admin);
        v.setLockedAt(LocalDateTime.now());
        afterCommit(() -> sse.broadcastAdminEvent(EVENT, id));
        return AgeVerificationDTO.from(v);
    }

    @Transactional
    public AgeVerificationDTO unlock(Long id) {
        AgeVerification v = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        v.release();
        afterCommit(() -> sse.broadcastAdminEvent(EVENT, id));
        return AgeVerificationDTO.from(v);
    }

    /**
     * Approves (with the birthdate read on the document: the declared one when it is right, otherwise the corrected
     * one, which replaces it on the profile) or refuses (with a reason). Either way the images are kept.
     */
    @Transactional
    public AgeVerification decide(Long id, boolean approved, LocalDate documentBirthdate, String comment, Admin admin) {
        AgeVerification v = pendingOrThrow(id);
        if (v.isUnderReview() && !lockExpired(v) && !v.getLockedByAdmin().getId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Being reviewed by another admin.");
        }
        Worker worker = v.getWorker();
        if (approved) {
            if (documentBirthdate == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The birthdate read on the document is required.");
            }
            LocalDate today = LocalDate.now();
            if (documentBirthdate.isAfter(today) || documentBirthdate.isBefore(today.minusYears(Worker.MAX_AGE))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid birthdate.");
            }
            if (documentBirthdate.isAfter(today.minusYears(18))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Under 18: the request must be refused.");
            }
            boolean corrected = !documentBirthdate.equals(worker.getBirthdate());
            worker.certifyAge(documentBirthdate, LocalDateTime.now());
            v.setStatus(CertificationStatus.CERTIFIED);
            v.setDocumentBirthdate(documentBirthdate);
            v.setComment(null);
            audit.log(admin, "AGE_CERTIFICATION_APPROVED", worker, "Age certified for worker #" + worker.getId()
                    + (corrected ? " (birthdate replaced by the one on the document)" : ""), null);
        } else {
            if (comment == null || comment.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A reason is required.");
            }
            v.setStatus(CertificationStatus.REJECTED);
            v.setComment(comment.trim());
            audit.log(admin, "AGE_CERTIFICATION_DENIED", worker, "Age certification denied for worker #" + worker.getId()
                    + ": " + comment.trim(), null);
        }
        finish(v, admin);
        return v;
    }

    /** Withdraws a certified age (a mistake, a forged document found later): the advertiser may send a new request. */
    @Transactional
    public void revoke(UUID workerId, String reason, Admin admin) {
        Worker worker = workerRepository.findById(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        if (!worker.hasAgeCertificationOnRecord()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This advertiser's age is not certified.");
        }
        worker.clearAgeCertification();
        repository.findByWorkerId(workerId).ifPresent(v -> {
            v.setStatus(CertificationStatus.NOT_CERTIFIED);
            v.setComment(reason);
            v.setProcessedAt(LocalDateTime.now());
            v.setProcessedByAdminId(admin.getId());
        });
        audit.log(admin, "AGE_CERTIFICATION_REVOKED", worker, "Age certification revoked for worker #" + workerId + ": " + reason, null);
        WorkerFullProfileDTO dto = WorkerFullProfileDTO.from(worker);
        afterCommit(() -> {
            sse.broadcastAdminEvent(EVENT, workerId);
            sse.emitEvent(workerId, "account-update", dto);
        });
    }

    private void finish(AgeVerification v, Admin admin) {
        UUID workerId = v.getWorker().getId();
        LocalDateTime now = LocalDateTime.now();
        v.setProcessedAt(now);
        v.setProcessedByAdminId(admin.getId());
        v.release();
        documents.findFirstByWorkerIdOrderBySubmittedAtDesc(workerId).ifPresent(d -> {
            d.setStatus(v.getStatus());
            d.setDecidedAt(now);
        });
        WorkerFullProfileDTO dto = WorkerFullProfileDTO.from(v.getWorker());
        afterCommit(() -> {
            sse.broadcastAdminEvent(EVENT, v.getId());
            sse.emitEvent(workerId, "account-update", dto);
        });
    }

    /** Every sending of an advertiser's identity documents, most recent first (admins). */
    @Transactional(readOnly = true)
    public List<IdentityDocumentDTO> documentsOf(UUID workerId) {
        if (!workerRepository.existsById(workerId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found");
        }
        return documents.findByWorkerIdOrderBySubmittedAtDesc(workerId).stream().map(IdentityDocumentDTO::from).toList();
    }

    private AgeVerification pendingOrThrow(Long id) {
        AgeVerification v = repository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
        if (v.getStatus() != CertificationStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is not awaiting approval.");
        }
        return v;
    }

    private boolean lockExpired(AgeVerification v) {
        return v.getLockedAt() != null && v.getLockedAt().isBefore(LocalDateTime.now().minus(LOCK_TIMEOUT));
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
