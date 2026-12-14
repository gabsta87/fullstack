package com.serv.controllers;

import com.serv.database.entities.Worker;
import com.serv.requests.AcceptWorkerTerms;
import com.serv.services.worker.WorkerTermsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** The advertisers' terms ({@code /account/worker}): their profile is public only once accepted. */
@RestController
@RequestMapping("/account/worker")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerTermsController {

    private final WorkerTermsService terms;

    /** Accepts the current version of the terms in the language read (409: a newer one, 404: none). */
    @PostMapping("/terms")
    public WorkerTermsService.TermsStatusDTO acceptTerms(@Valid @RequestBody AcceptWorkerTerms req, Worker worker) {
        return terms.accept(req, worker);
    }
}
