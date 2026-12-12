package com.serv.controllers;

import com.serv.database.entities.Worker;
import com.serv.dto.DirectoryDTO.LookupResult;
import com.serv.dto.DirectoryDTO.Status;
import com.serv.requests.DirectoryRequests;
import com.serv.services.directory.DirectoryService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Phone directory, advertiser side (workers only, see {@code SecurityConfig}). Numbers travel in request bodies,
 * never in URLs (which end up in logs).
 */
@RestController
@RequestMapping("/account/worker/directory")
@RequiredArgsConstructor
public class WorkerDirectoryController {

    private final DirectoryService directoryService;

    @GetMapping("/status")
    public Status status(Worker worker) {
        return directoryService.status(worker);
    }

    @PostMapping("/lookup")
    public LookupResult lookup(@Valid @RequestBody DirectoryRequests.Phone body, Worker worker) {
        return directoryService.lookup(worker, body.phone());
    }

    /** Rates a number, or changes one's rating of it. Returns the new status (access, next rating). */
    @PutMapping("/rating")
    public Status rate(@Valid @RequestBody DirectoryRequests.Rating body, Worker worker) {
        return directoryService.rate(worker, body);
    }

    @PostMapping("/rating/remove")
    public ResponseEntity<Void> remove(@Valid @RequestBody DirectoryRequests.Phone body, Worker worker) {
        directoryService.remove(worker, body.phone());
        return ResponseEntity.noContent().build();
    }
}
