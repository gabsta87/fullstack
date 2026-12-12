package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.CertificationRequestDTO;
import com.serv.dto.CertificationReviewDTO;
import com.serv.dto.CertificationRevocationDTO;
import com.serv.services.MediaStorageService;
import com.serv.services.admin.CertificationReviewService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Certifications tab: review of the photo certification requests, and the private certification photos. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminCertificationController {

    private final CertificationReviewService reviews;
    private final MediaStorageService mediaStorageService;

    @GetMapping("/certification-requests")
    public List<CertificationRequestDTO> pending() {
        return reviews.pending();
    }

    /** Takes the request for review (409 if another admin has it). */
    @PostMapping("/certification-request/{requestId}/lock")
    public CertificationRequestDTO lock(@PathVariable Long requestId, Admin admin) {
        return reviews.lock(requestId, admin);
    }

    @PostMapping("/certification-request/{requestId}/unlock")
    public CertificationRequestDTO unlock(@PathVariable Long requestId) {
        return reviews.unlock(requestId);
    }

    @PostMapping("/profiles/verify-certification")
    public CertificationRequestDTO decide(@Valid @RequestBody CertificationReviewDTO dto, Admin admin) {
        return reviews.decide(dto, admin);
    }

    @PostMapping("/profiles/revoke-certification")
    public CertificationRequestDTO revoke(@Valid @RequestBody CertificationRevocationDTO dto, Admin admin) {
        return reviews.revoke(dto, admin);
    }

    /** Certification photos are private: they are only served here, to admins, and never cached. */
    @GetMapping("/certification-photos/{workerId}/{fileName}")
    public ResponseEntity<Resource> photo(@PathVariable UUID workerId, @PathVariable String fileName) {
        return mediaStorageService.findCertificationPhoto(workerId, fileName)
                .map(path -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(CacheControl.noStore().cachePrivate())
                        .body((Resource) new FileSystemResource(path)))
                .orElse(ResponseEntity.notFound().build());
    }
}
