package com.serv.controllers;

import com.serv.database.entities.Worker;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.services.worker.WorkerCertificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/**
 * The logged-in advertiser's photo certification ({@code /account/worker}). The age certification is in
 * {@link AgeVerificationController}.
 */
@Slf4j
@RestController
@RequestMapping("/account/worker")
@PreAuthorize("hasRole('WORKER')")
@RequiredArgsConstructor
public class WorkerCertificationController {

    private final WorkerCertificationService certifications;

    /** Starts a request: the code to hold on the certification photo. */
    @GetMapping("/request-certification")
    public WorkerFullProfileDTO requestCertification(Worker worker) {
        return certifications.request(worker);
    }

    @PostMapping("/certification-photo")
    public ResponseEntity<?> uploadCertificationPhoto(@RequestParam("file") MultipartFile file, Worker worker) {
        try {
            return ResponseEntity.ok(certifications.uploadPhoto(file, worker));
        } catch (IOException e) {
            log.error("Could not store certification photo of worker {}", worker.getId(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("message", "Could not store the file."));
        } catch (IllegalArgumentException e) {
            log.warn("SECURITY certification photo refused for worker {}: {}", worker.getId(), e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }
}
