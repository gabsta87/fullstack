package com.serv.controllers;

import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Worker;
import com.serv.dto.AgeVerificationDTO;
import com.serv.dto.IdentityDocumentDTO;
import com.serv.services.AgeVerificationService;
import com.serv.services.MediaStorageService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Age certification: the advertiser sends the identity document (front and back) and a selfie holding it; an admin
 * (Moderation right) decides. The images are kept (legal obligation) and served to admins only.
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AgeVerificationController {

    private final AgeVerificationService service;
    private final MediaStorageService storage;

    /** approved: documentBirthdate required (the one read on the document); refused: comment required. */
    public record AgeDecision(@NotNull Boolean approved, LocalDate documentBirthdate,
                              @Size(max = InputLimits.REASON_MAX) String comment) {}

    public record AgeRevocation(@NotNull UUID workerId, @NotBlank @Size(max = InputLimits.REASON_MAX) String reason) {}

    // ── Advertiser ───────────────────────────────────────────────────────────

    @PostMapping("/account/worker/age-verification")
    public ResponseEntity<?> submit(@RequestParam("document") MultipartFile document,
                                    @RequestParam("documentBack") MultipartFile documentBack,
                                    @RequestParam("selfie") MultipartFile selfie, Worker worker) {
        try {
            return ResponseEntity.ok(service.submit(worker.getId(), document, documentBack, selfie));
        } catch (IllegalArgumentException e) {
            log.warn("SECURITY age verification image refused for worker {}: {}", worker.getId(), e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (IOException e) {
            log.error("Could not store the age verification images of worker {}", worker.getId(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(Map.of("message", "Could not store the file."));
        }
    }

    // ── Admins ───────────────────────────────────────────────────────────────

    @GetMapping("/admin/age-verifications")
    public List<AgeVerificationDTO> pending() {
        return service.pending();
    }

    @PostMapping("/admin/age-verifications/{id}/lock")
    public AgeVerificationDTO lock(@PathVariable Long id, Admin admin) {
        return service.lock(id, admin);
    }

    @PostMapping("/admin/age-verifications/{id}/unlock")
    public AgeVerificationDTO unlock(@PathVariable Long id) {
        return service.unlock(id);
    }

    @PostMapping("/admin/age-verifications/{id}/decision")
    public ResponseEntity<Void> decide(@PathVariable Long id, @Valid @RequestBody AgeDecision body, Admin admin) {
        service.decide(id, body.approved(), body.documentBirthdate(), body.comment(), admin);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/age-verifications/revoke")
    public ResponseEntity<Void> revoke(@Valid @RequestBody AgeRevocation body, Admin admin) {
        service.revoke(body.workerId(), body.reason().trim(), admin);
        return ResponseEntity.noContent().build();
    }

    /** Every sending of an advertiser's identity documents, most recent first (closed accounts included). */
    @GetMapping("/admin/workers/{workerId}/identity-documents")
    public List<IdentityDocumentDTO> documents(@PathVariable UUID workerId) {
        return service.documentsOf(workerId);
    }

    /** The images are private: served only here, to admins, never cached. */
    @GetMapping("/admin/age-documents/{workerId}/{fileName}")
    public ResponseEntity<Resource> image(@PathVariable UUID workerId, @PathVariable String fileName) {
        return storage.findAgeDocument(workerId, fileName)
                .map(path -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noStore().cachePrivate())
                        .body((Resource) new FileSystemResource(path)))
                .orElse(ResponseEntity.notFound().build());
    }
}
