package com.serv.controllers;

import com.serv.database.entities.Worker;
import com.serv.dto.PresencePeriodDTO;
import com.serv.requests.UpdatePresence;
import com.serv.services.worker.WorkerPresenceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** The advertisers' presence calendar ({@code /account/worker/presence}): a forecast, never a booking. */
@RestController
@RequestMapping("/account/worker")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerPresenceController {

    private final WorkerPresenceService presence;

    /** Replaces the whole calendar and returns the stays not over yet. */
    @PutMapping("/presence")
    public List<PresencePeriodDTO> replace(@Valid @RequestBody UpdatePresence req, Worker worker) {
        return presence.replace(req, worker);
    }
}
