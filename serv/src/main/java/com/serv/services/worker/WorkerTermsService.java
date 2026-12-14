package com.serv.services.worker;

import com.serv.database.entities.LegalText;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.LegalTextRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.requests.AcceptWorkerTerms;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/** The advertisers' terms: their profile is public only once they accepted the current version. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class WorkerTermsService {

    private final WorkerAccounts accounts;
    private final WorkerRepository workerRepository;
    private final LegalTextRepository legalTextRepository;

    /** Whether the advertiser accepted the current worker terms. */
    public record TermsStatusDTO(boolean accepted, String language, Integer version, Instant acceptedAt) {
        static TermsStatusDTO of(Worker worker) {
            return new TermsStatusDTO(worker.isTermsAccepted(), worker.getTermsLanguage(),
                    worker.getTermsVersion(), worker.getTermsAcceptedAt());
        }
    }

    /**
     * Accepts the terms shown to the advertiser. Only the current version of that language is accepted (409 if the
     * admins published a newer one meanwhile, 404 if there is none in that language).
     */
    public TermsStatusDTO accept(AcceptWorkerTerms req, Worker user) {
        LegalText current = legalTextRepository
                .findFirstByNameAndLanguageOrderByVersionDesc(LegalText.WORKER_TERMS, req.language())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No terms in this language."));
        if (current.getVersion() != req.version()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "These terms are not the current version.");
        }
        Worker worker = accounts.load(user);
        worker.setTermsAccepted(true);
        worker.setTermsLanguage(current.getLanguage());
        worker.setTermsVersion(current.getVersion());
        worker.setTermsAcceptedAt(Instant.now());
        worker.setTermsGraceUntil(null);
        Worker saved = workerRepository.save(worker);
        log.info("Worker {} accepted the worker terms {} v{}", saved.getId(), current.getLanguage(), current.getVersion());
        return TermsStatusDTO.of(saved);
    }
}
