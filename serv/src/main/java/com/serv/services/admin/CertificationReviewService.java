package com.serv.services.admin;

import com.serv.common.CertificationStatus;
import com.serv.common.SettingKey;
import com.serv.database.entities.Admin;
import com.serv.database.entities.CertificationRequest;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.CertificationRequestRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.CertificationRequestDTO;
import com.serv.dto.CertificationReviewDTO;
import com.serv.dto.CertificationRevocationDTO;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.AdminAuditService;
import com.serv.services.SettingsService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Review of the photo certifications by the admins (certifications tab): the requests waiting for an admin, the
 * lock that keeps two admins off the same request, the decision and the revocation. The advertiser sees each
 * change live; the other admins' lists refresh. (Age certifications: AgeVerificationService.)
 */
@Service
@RequiredArgsConstructor
public class CertificationReviewService {

    /** A review left open (page closed without unlocking) is released after this. */
    private static final long LOCK_MINUTES = 1;

    private final CertificationRequestRepository requestRepository;
    private final WorkerRepository workerRepository;
    private final SettingsService settingsService;
    private final SseStreamService sse;
    private final AdminAuditService audit;

    /** Requests waiting for an admin; stale locks are released on the way (no scheduled job). */
    @Transactional
    public List<CertificationRequestDTO> pending() {
        LocalDateTime staleBefore = LocalDateTime.now().minusMinutes(LOCK_MINUTES);
        List<CertificationRequest> requests = requestRepository.findByStatus(CertificationStatus.PENDING_APPROVAL);
        for (CertificationRequest req : requests) {
            if (req.isUnderReview() && req.getLockedAt() != null && req.getLockedAt().isBefore(staleBefore)) {
                req.setUnderReview(false);
                req.setLockedByAdmin(null);
                req.setLockedAt(null);
                requestRepository.save(req);
            }
        }
        return requests.stream().map(CertificationRequestDTO::forReview).toList();
    }

    /** 409 if another admin is already reviewing it. */
    @Transactional
    public CertificationRequestDTO lock(Long requestId, Admin admin) {
        CertificationRequest request = find(requestId);
        if (request.isUnderReview()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Already under review.");
        }
        request.setUnderReview(true);
        request.setLockedByAdmin(admin);
        request.setLockedAt(LocalDateTime.now());
        CertificationRequest saved = requestRepository.save(request);
        sse.broadcastAdminEvent("CERTIFICATION_UPDATED", request.getId());
        return CertificationRequestDTO.from(saved);
    }

    @Transactional
    public CertificationRequestDTO unlock(Long requestId) {
        CertificationRequest request = find(requestId);
        request.setUnderReview(false);
        request.setLockedByAdmin(null);
        CertificationRequest saved = requestRepository.save(request);
        sse.broadcastAdminEvent("CERTIFICATION_UPDATED", request.getId());
        return CertificationRequestDTO.from(saved);
    }

    /** Approved: certified for the validity set in the settings. Refused: with the reason shown to the advertiser. */
    @Transactional
    public CertificationRequestDTO decide(CertificationReviewDTO dto, Admin admin) {
        CertificationRequest request = find(dto.requestId());
        Worker worker = request.getWorker();
        if (worker == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found");
        }
        if (request.getStatus() != CertificationStatus.PENDING_APPROVAL) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This request is not awaiting approval.");
        }

        CertificationRequest saved;
        if (dto.approved()) {
            request.setStatus(CertificationStatus.CERTIFIED);
            saved = requestRepository.save(request);
            worker.certify(LocalDateTime.now(),
                    settingsService.get(SettingKey.CERTIFICATION_VALIDITY_MONTHS),
                    settingsService.get(SettingKey.CERTIFICATION_RENEWAL_MONTHS));
            worker.setVerificationCode(null);
            workerRepository.save(worker);
            audit.log(admin, "CERTIFICATION_APPROVED", worker, "Certification approved for worker #" + worker.getId(), null);
        } else {
            request.setStatus(CertificationStatus.REJECTED);
            request.setProcessedAt(LocalDateTime.now());
            request.setUnderReview(false);
            request.setLockedByAdmin(null);
            request.setComment(dto.comment());
            saved = requestRepository.save(request);
            audit.log(admin, "CERTIFICATION_DENIED", worker,
                    "Certification denied for worker #" + worker.getId() + ": " + dto.comment(), null);
        }
        sse.broadcastAdminEvent("CERTIFICATION_UPDATED", saved.getId());
        sse.emitEvent(worker.getId(), "account-update", WorkerFullProfileDTO.from(worker));
        return CertificationRequestDTO.from(saved);
    }

    /** Ends a valid certification (with the reason, in the audit log). */
    @Transactional
    public CertificationRequestDTO revoke(CertificationRevocationDTO dto, Admin admin) {
        Worker worker = workerRepository.findById(dto.workerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        if (worker.getLastCertificationRequest() == null || !worker.isCertified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This worker has no valid certification.");
        }
        worker.clearCertification();
        CertificationRequest saved = requestRepository.save(worker.getLastCertificationRequest());
        workerRepository.save(worker);
        audit.log(admin, "CERTIFICATION_REVOKED", worker,
                "Certification revoked for worker #" + worker.getId() + ": " + dto.reason(), null);
        sse.broadcastAdminEvent("CERTIFICATION_UPDATED", saved.getId());
        sse.emitEvent(worker.getId(), "account-update", WorkerFullProfileDTO.from(worker));
        return CertificationRequestDTO.from(saved);
    }

    private CertificationRequest find(Long requestId) {
        return requestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));
    }
}
