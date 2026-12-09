package com.serv.controllers;

import com.serv.common.AdminRight;
import com.serv.common.CertificationStatus;
import com.serv.common.ReportStatus;
import com.serv.database.entities.*;
import com.serv.database.repositories.*;
import com.serv.dto.*;
import com.serv.requests.admin.*;
import com.serv.services.PasswordResetService;
import com.serv.services.SseStreamService;
import com.serv.services.UserCleanupService;
import com.serv.common.InputLimits;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.LocalDateTime;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@lombok.extern.slf4j.Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminController {

    private final WorkerRepository workerRepository;
    private final UserRepository userRepository;
    private final AdminRepository adminRepository;
    private final AdminAuditLogRepository auditLogRepository;
    private final GeographicZoneRepository geographicZoneRepository;
    private final ServiceRepository serviceRepository;
    private final LegalTextRepository legalTextRepository;
    private final SseStreamService sseStreamService;
    private final PasswordResetService passwordResetService;
    private final CommentRepository commentRepository;
    private final GeographicZoneRepository zoneRepository;
    private final CertificationRequestRepository certificationRequestRepository;
    private final UserCleanupService userCleanupService;
    private final ReportRepository reportRepository;
    private final com.serv.services.MediaStorageService mediaStorageService;
    private final com.serv.services.SettingsService settingsService;
    private final com.serv.services.AdminAuditService adminAuditService;
    private final com.serv.services.CityAlertService cityAlertService;
    private final ClientRepository clientRepository;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamAdmin(Admin adminArg) {
        return sseStreamService.createAdminStream(adminArg.getId());
    }

    // USERS

    @GetMapping("/users")
    @Transactional(readOnly = true)
    public ResponseEntity<List<AdminUserDTO>> getAllUsers() {
        // 1. Load all users and all certification requests at once
        List<VenusUser> users = userRepository.findAll();

        // Map each workerId to its request date
        Map<UUID, String> requestDatesMap = certificationRequestRepository.findAll().stream()
                .filter(req -> req.getWorker() != null && req.getCreatedAt() != null)
                .collect(Collectors.toMap(
                        req -> req.getWorker().getId(),
                        req -> req.getCreatedAt().toString(),
                        (existing, replacement) -> existing // Keep the first one on duplicates
                ));

        // 2. Map to DTOs with the matching request date
        List<AdminUserDTO> userDTOs = users.stream()
                .map(user -> {
                    String reqDate = (user instanceof Worker w) ? requestDatesMap.get(w.getId()) : null;
                    return AdminUserDTO.from(user, reqDate, sseStreamService.isAdminOnline(user.getId()));
                })
                .toList();

        return ResponseEntity.ok(userDTOs);
    }

    @DeleteMapping("/users/{id}")
    @Transactional
    public ResponseEntity<?> deleteUser(@PathVariable UUID id, Admin admin) {
        VenusUser userToDelete = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        // An admin cannot delete their own account
        if (userToDelete.getId().equals(admin.getId())) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "An admin cannot suppress himself"));
        }
        requireAuthorityOver(admin, userToDelete);

        // Delete the account and all its data
        userCleanupService.deleteUserCompletely(userToDelete);

        // Audit Log
        logAdminAction(admin, "DELETE_USER", Map.of("userId", id.toString(), "role", userToDelete.getRole().name(),
                        "username", String.valueOf(userToDelete.getUsername())),
                "Account deleted " + userToDelete.getEmail());
        sseStreamService.broadcastAdminEvent("USERS_UPDATED", id);
        sseStreamService.endSession(id);

        return ResponseEntity.ok(Map.of("message", "User deleted successfully"));
    }

    // WORKERS PROFILES

    @Transactional(readOnly = true)
    @GetMapping("/workers/{workerId}")
    public ResponseEntity<WorkerFullProfileDTO> getWorkerProfileForAdmin(@PathVariable UUID workerId) {
        Worker worker = workerRepository.findByIdWithPhotos(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        return ResponseEntity.ok(WorkerFullProfileDTO.from(worker));
    }

    @PostMapping("/profiles/{id}/status")
    @Transactional
    public ResponseEntity<?> updateWorkerStatus(@PathVariable UUID id, @RequestBody UpdateWorkerStatus req, Admin admin) {
        VenusUser targetUser = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));

        if (targetUser.getId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An admin cannot change his own status.");
        }
        requireAuthorityOver(admin, targetUser);

        StringBuilder changes = new StringBuilder();

        if (req.locked() != null) {
            targetUser.setLocked(req.locked());
            changes.append("Locked: ").append(req.locked()).append(" ");
        }
        if (req.banned() != null) {
            targetUser.setBanned(req.banned());
            changes.append("Banned: ").append(req.banned()).append(" ");
        }

        VenusUser savedUser = userRepository.save(targetUser);
        logAdminAction(admin, statusAction(targetUser), targetUser, "Status updated -> " + changes.toString().trim());

        // Live updates: the other admins refresh their table, the advertiser sees the change (or is logged out)
        sseStreamService.broadcastAdminEvent("USERS_UPDATED", savedUser.getId());
        if (savedUser.isBanned() || (savedUser.isAdmin() && savedUser.isLocked())) {
            // A locked admin cannot use the site either (see VenusJwtAuthenticationConverter)
            sseStreamService.endSession(savedUser.getId());
        } else if (savedUser instanceof Worker worker) {
            sseStreamService.emitEvent(worker.getId(), "account-update", WorkerFullProfileDTO.from(worker));
            // Public again (unbanned, unlocked) in a zone where it was never announced: city alerts
            cityAlertService.checkArrival(worker.getId());
        }

        return ResponseEntity.ok(AdminUserDTO.from(savedUser, sseStreamService.isAdminOnline(savedUser.getId())));
    }

    @PostMapping("/profiles/update-days")
    @Transactional
    public ResponseEntity<?> updateDays(@Valid @RequestBody UpdateWorkerDays req, Admin admin) {
        Worker targetWorker = workerRepository.findById(req.workerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));

        int oldDays = targetWorker.getRemainingDaysCredit() != null ? targetWorker.getRemainingDaysCredit() : 0;
        targetWorker.setRemainingDaysCredit(req.newDaysValue());

        Worker savedWorker = workerRepository.save(targetWorker);

        logAdminAction(admin, "UPDATE_CREDIT_DAYS", targetWorker, String.format("Days modified: %d -> %d | Cause: %s", oldDays, req.newDaysValue(), req.reason()));
        return ResponseEntity.ok(WorkerFullProfileDTO.from(savedWorker));
    }

    // CERTIFICATIONS

    @Transactional
    @GetMapping("/certification-requests")
    public ResponseEntity<List<CertificationRequestDTO>> getPendingRequests() {
        LocalDateTime expirationThreshold = LocalDateTime.now().minusMinutes(1);

        List<CertificationRequest> requests = certificationRequestRepository.findByStatus(CertificationStatus.PENDING_APPROVAL);

        for (CertificationRequest req : requests) {
            if (req.isUnderReview() && req.getLockedAt() != null && req.getLockedAt().isBefore(expirationThreshold)) {
                req.setUnderReview(false);
                req.setLockedByAdmin(null);
                req.setLockedAt(null);
                certificationRequestRepository.save(req);
            }
        }

        return ResponseEntity.ok(requests.stream().map(CertificationRequestDTO::forReview).collect(Collectors.toList()));
    }

    @Transactional
    @PostMapping("/certification-request/{requestId}/lock")
    public ResponseEntity<?> lockCertificationReview(@PathVariable Long requestId, Admin admin) {
        CertificationRequest certificationRequest = certificationRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

        if (certificationRequest.isUnderReview()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }

        certificationRequest.setUnderReview(true);
        certificationRequest.setLockedByAdmin( admin );
        certificationRequest.setLockedAt(LocalDateTime.now());
        CertificationRequest saved = certificationRequestRepository.save(certificationRequest);
        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", certificationRequest.getId());

        return ResponseEntity.ok(CertificationRequestDTO.from(saved));
    }

    @Transactional
    @PostMapping("/certification-request/{requestId}/unlock")
    public ResponseEntity<?> unlockCertificationReview(@PathVariable Long requestId) {
        CertificationRequest certificationRequest = certificationRequestRepository.findById(requestId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

        certificationRequest.setUnderReview(false);
        certificationRequest.setLockedByAdmin(null);
        CertificationRequest saved = certificationRequestRepository.save(certificationRequest);
        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", certificationRequest.getId());
        return ResponseEntity.ok(CertificationRequestDTO.from(saved));
    }

    @PostMapping("/profiles/verify-certification")
    @Transactional
    public ResponseEntity<?> processCertification(@Valid @RequestBody CertificationReviewDTO dto, Admin admin) {
        CertificationRequest request = certificationRequestRepository.findById(dto.requestId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Request not found"));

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
            saved = certificationRequestRepository.save(request);

            worker.certify(LocalDateTime.now(),
                    settingsService.get(com.serv.common.SettingKey.CERTIFICATION_VALIDITY_MONTHS),
                    settingsService.get(com.serv.common.SettingKey.CERTIFICATION_RENEWAL_MONTHS));
            worker.setVerificationCode(null);
            workerRepository.save(worker);

            logAdminAction(admin, "CERTIFICATION_APPROVED", worker, "Certification approved for worker #" + worker.getId());

        } else {
            request.setStatus(CertificationStatus.REJECTED);
            request.setProcessedAt(LocalDateTime.now());
            request.setUnderReview(false);
            request.setLockedByAdmin(null);
            request.setComment(dto.comment());

            saved = certificationRequestRepository.save(request);
            logAdminAction(admin, "CERTIFICATION_DENIED", worker, "Certification denied for worker #" + worker.getId() + ": " + dto.comment());
        }
        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", saved.getId());

        WorkerFullProfileDTO workerDto = WorkerFullProfileDTO.from(worker);
        sseStreamService.emitEvent(worker.getId(), "account-update", workerDto);

        return ResponseEntity.ok(CertificationRequestDTO.from(saved));
    }

    @Transactional
    @PostMapping("/profiles/revoke-certification")
    public ResponseEntity<?> revokeCertification(@Valid @RequestBody CertificationRevocationDTO dto, Admin admin) {
        Worker worker = workerRepository.findById(dto.workerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        if (worker.getLastCertificationRequest() == null || !worker.isCertified()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This worker has no valid certification.");
        }

        worker.clearCertification();

        CertificationRequest savedRequest = certificationRequestRepository.save(worker.getLastCertificationRequest());
        workerRepository.save(worker);

        logAdminAction(admin, "CERTIFICATION_REVOKED", worker, "Certification revoked for worker #" + worker.getId() + ": " + dto.reason());

        sseStreamService.broadcastAdminEvent("CERTIFICATION_UPDATED", savedRequest.getId());

        WorkerFullProfileDTO workerDto = WorkerFullProfileDTO.from(worker);
        sseStreamService.emitEvent(worker.getId(), "account-update", workerDto);

        return ResponseEntity.ok(CertificationRequestDTO.from(savedRequest));
    }

    /**
     * Certification photos are private: they are only served here, to admins, and never cached.
     */
    @GetMapping("/certification-photos/{workerId}/{fileName}")
    public ResponseEntity<org.springframework.core.io.Resource> getCertificationPhoto(@PathVariable UUID workerId,
                                                                                      @PathVariable String fileName) {
        return mediaStorageService.findCertificationPhoto(workerId, fileName)
                .map(path -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .cacheControl(org.springframework.http.CacheControl.noStore().cachePrivate())
                        .body((org.springframework.core.io.Resource) new org.springframework.core.io.FileSystemResource(path)))
                .orElse(ResponseEntity.notFound().build());
    }

    // SERVICES

    /**
     * Creates or updates a service.
     */
    @PostMapping("/service")
    @Transactional
    public ResponseEntity<?> saveOrUpdateService(@Valid @RequestBody UpdateService service, Admin admin) {

        boolean isUpdate = service.id() != null;
        String trimmedName = service.name().trim();

        if (isUpdate) {
            Service existing = serviceRepository.findById(service.id()).orElse(null);
            if (existing == null) return ResponseEntity.notFound().build();
            if (serviceNameTaken(trimmedName, existing.getId())) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body("Service already exists");
            }

            String oldName = existing.getName();
            existing.setName(service.name().trim());
            if(service.description() != null)
                existing.setDescription(service.description());
            serviceRepository.save(existing);

            logAdminAction(admin, "UPDATE_SERVICE", existing, String.format("Service %s renamed to %s", oldName, existing.getName()));
        } else {
            if (serviceNameTaken(trimmedName, null)) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body("Service already exists");
            }
            Service newService = new Service();
            newService.setName(service.name().trim());
            if(service.description() != null)
                newService.setDescription(service.description());
            serviceRepository.save(newService);

            logAdminAction(admin, "CREATE_SERVICE", newService, "Service created: " + newService.getName());
        }

        List<ServiceDTO> updatedServices = serviceRepository.findAll().stream().map(ServiceDTO::from).collect(Collectors.toList());

        sseStreamService.broadcastAdminEvent("SERVICES_UPDATED", updatedServices);

        return ResponseEntity.ok(updatedServices);
    }

    @DeleteMapping("/services/{id}")
    @Transactional
    public ResponseEntity<?> deleteService(@PathVariable int id, Admin admin) {
        Service service = serviceRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found"));

        // 1. Keep the details for the audit log
        String serviceName = service.getName();

        // 2. Suppression effective
        serviceRepository.delete(service);

        // 3. Audit log
        logAdminAction(admin, "DELETE_SERVICE", Map.of("id", id, "name", serviceName), "Service deleted: " + serviceName);

        // 4. Reload the updated list of services
        List<ServiceDTO> updatedServices = serviceRepository.findAll()
                .stream()
                .map(ServiceDTO::from)
                .collect(Collectors.toList());

        // 5. Notify the other admins (SSE)
        sseStreamService.broadcastAdminEvent("SERVICES_UPDATED", updatedServices);

        // 6. HTTP response
        return ResponseEntity.ok(updatedServices);
    }

    // LEGAL TEXTS

    @PostMapping("/legal")
    @Transactional
    public ResponseEntity<?> updateLegalText(@Valid @RequestBody UpdateLegalText req, Admin admin) {
        // A new version is added: previous versions stay as proof of what was accepted
        var current = legalTextRepository.findFirstByNameAndLanguageOrderByVersionDesc(req.key(), req.language());
        if (current.isPresent() && current.get().getContent().equals(req.content())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Same text as the current version."));
        }
        int previous = current.map(LegalText::getVersion).orElse(0);
        boolean minor = previous > 0 && Boolean.TRUE.equals(req.minorChange());
        LegalText legal = new LegalText();
        legal.setName(req.key());
        legal.setLanguage(req.language());
        legal.setContent(req.content());
        legal.setVersion(previous + 1);
        legal.setLastUpdate(LocalDateTime.now());
        legal.setAuthor(admin);
        legal.setMinorChange(minor);
        legalTextRepository.save(legal);

        String details = "Legal text updated: " + req.key() + " (" + req.language() + ") v" + legal.getVersion();
        if (minor) {
            details += ", minor change: earlier acceptances kept";
        } else if (LegalText.WORKER_TERMS.equals(req.key())) {
            // The advertisers who accepted the previous version keep a public profile for a while to accept this one
            int days = settingsService.get(com.serv.common.SettingKey.TERMS_ACCEPTANCE_DAYS);
            java.time.Instant graceUntil = days > 0 ? java.time.Instant.now().plus(java.time.Duration.ofDays(days)) : null;
            int advertisers = workerRepository.clearTermsAcceptance(req.language(), graceUntil);
            details += ", " + advertisers + " advertiser(s) must accept it again within " + days + " day(s)";
        }
        logAdminAction(admin, "UPDATE_LEGAL_TEXT", legal, details);
        return ResponseEntity.ok(Map.of("success", true, "version", legal.getVersion()));
    }

    // SETTINGS

    @GetMapping("/settings")
    public List<SettingDTO> getSettings() {
        return settingsService.all();
    }

    @PutMapping("/settings")
    @Transactional
    public List<SettingDTO> updateSettings(@Valid @RequestBody UpdateSettings req, Admin admin) {
        var changed = settingsService.update(req.values(), admin.getId());
        if (!changed.isEmpty()) {
            Map<String, Object> changes = new java.util.LinkedHashMap<>();
            changed.forEach((key, values) -> changes.put(key.name(), Map.of("from", values[0], "to", values[1])));
            String details = changed.entrySet().stream()
                    .map(e -> e.getKey().name() + ": " + e.getValue()[0] + " -> " + e.getValue()[1])
                    .collect(Collectors.joining(", "));
            logAdminAction(admin, "SETTINGS_UPDATED", Map.of("type", "SETTINGS", "changes", changes),
                    "Settings updated: " + details);
            sseStreamService.broadcastAdminEvent("SETTINGS_UPDATED", "");
        }
        return settingsService.all();
    }

    // REGIONS

    @Transactional(readOnly = true)
    @GetMapping("/regions-flat")
    public ResponseEntity<List<GeographicZoneWithParentDTO>> getAllLocationsFlat() {
        List<GeographicZoneWithParentDTO> zones = zoneRepository.findAll().stream()
                .map(GeographicZoneWithParentDTO::from)
                .toList();
        return ResponseEntity.ok(zones);
    }

    @DeleteMapping("/regions/{id}")
    @Transactional
    public ResponseEntity<?> deleteRegion(@PathVariable int id, Admin admin) {
        GeographicZone zone = geographicZoneRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Region not found"));

        // 1. Collect the zone id and its direct children (2 levels max)
        List<Integer> zoneIdsToCheck = new java.util.ArrayList<>();
        zoneIdsToCheck.add(zone.getId());

        // Child zones
        List<GeographicZone> childrenZones = geographicZoneRepository.findByParentId(id);
        for (GeographicZone child : childrenZones) {
            zoneIdsToCheck.add(child.getId());
        }

        // 2. Count the advertisers in the zone OR in its children
        long totalWorkers = workerRepository.countByGeographicZoneIdIn(zoneIdsToCheck);
        if (totalWorkers > 0) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of(
                    "error", "This region (or one of its sub-regions) cannot be deleted: " + totalWorkers + " advertiser(s) are attached to it."
            ));
        }

        // 3. Keep the details for the audit log
        String zoneName = zone.getName();

        // 4. Delete (children are removed by the cascade); the visitors' city alerts on them end
        clientRepository.clearAlertsOn(zoneIdsToCheck);
        geographicZoneRepository.delete(zone);

        // 5. Audit log
        logAdminAction(admin, "DELETE_REGION", Map.of("id", id, "name", zoneName), "Region deleted: " + zoneName);

        // 6. Reload the updated list of regions
        List<GeographicZoneWithChildrenDTO> updatedZones = geographicZoneRepository.findAll()
                .stream()
                .map(GeographicZoneWithChildrenDTO::from)
                .collect(Collectors.toList());

        // 7. Notify the other admins (SSE)
        sseStreamService.broadcastAdminEvent("REGIONS_UPDATED", updatedZones);

        // 8. HTTP response
        return ResponseEntity.ok(updatedZones);
    }

    @PostMapping("/region")
    @Transactional
    public ResponseEntity<List<GeographicZoneWithParentDTO>> updateRegion(Admin admin, @Valid @RequestBody UpdateRegion region){
        GeographicZone savedZone;
        if(region.id() == null){
            // Create new Region
            GeographicZone newZone = new GeographicZone();
            newZone.setName(region.name().trim());

            if (region.parentId() != null) {
                GeographicZone parent = geographicZoneRepository.findById(region.parentId()).orElse(null);
                if (parent == null) return ResponseEntity.notFound().build();
                newZone.setParent(parent);
            } else {
                newZone.setParent(null);
            }

            if (zoneNameTaken(newZone.getName(), newZone.getParent(), null)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Region already exists.");
            }
            savedZone = geographicZoneRepository.save(newZone);

            logAdminAction(admin,"ZONE_CREATED", savedZone,"Zone "+ region.name() +" with "+ (newZone.getParent() != null ? newZone.getParent().getName() : "no parent") +" created");
        }else{
            // Modify existing Region
            GeographicZone zone = geographicZoneRepository.findById(region.id()).orElse(null);
            if(zone == null) return ResponseEntity.notFound().build();

            String oldName = zone.getName();
            String oldParentName = (zone.getParent() != null) ? zone.getParent().getName() : "Aucun";

            // A null parentId makes the zone a root zone
            if (region.parentId() != null) {
                GeographicZone parentZone = geographicZoneRepository.findById(region.parentId()).orElse(null);
                if(parentZone == null) return ResponseEntity.notFound().build();
                if (createsCycle(zone, parentZone)) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A region cannot be its own ancestor.");
                }
                zone.setParent(parentZone);
            } else {
                zone.setParent(null); // Becomes a root zone
            }

            if (zoneNameTaken(region.name().trim(), zone.getParent(), zone.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Region already exists.");
            }
            zone.setName(region.name().trim());
            geographicZoneRepository.save(zone);

            String newParentName = (zone.getParent() != null) ? zone.getParent().getName() : "Aucun";
            logAdminAction(admin, "ZONE_MODIFIED", zone, "Zone " + oldName + " with parent " + oldParentName + " modified to " + zone.getName() + " with parent " + newParentName);
        }

        List<GeographicZoneWithParentDTO> updatedZones = geographicZoneRepository.findAll().stream().map(GeographicZoneWithParentDTO::from).collect(Collectors.toList());

        sseStreamService.broadcastAdminEvent("REGIONS_UPDATED", updatedZones);

        return ResponseEntity.ok(updatedZones);
    }

    /** Another service has this name, whatever the case. */
    private boolean serviceNameTaken(String name, Integer exceptId) {
        return serviceRepository.findByNameIgnoreCase(name).stream().anyMatch(s -> !s.getId().equals(exceptId));
    }

    /**
     * Another region has this name (whatever the case) under the same parent. The same name under two
     * different parents stays possible (e.g. "Centre" in two cities).
     */
    private boolean zoneNameTaken(String name, GeographicZone parent, Integer exceptId) {
        Integer parentId = parent == null ? null : parent.getId();
        return geographicZoneRepository.findByNameIgnoreCase(name).stream()
                .anyMatch(z -> !z.getId().equals(exceptId)
                        && java.util.Objects.equals(z.getParent() == null ? null : z.getParent().getId(), parentId));
    }

    // COMMENTS

    @DeleteMapping("/comments/{id}")
    @Transactional
    public ResponseEntity<?> deleteComment(@PathVariable Long id, Admin admin) {
        Comment c = commentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));

        Worker targetWorker = c.getWorker();
        if (c.getAuthor() != null) {
            c.getAuthor().removeComment(c);
        }

        List<CommentDTO> remainingComments = List.of();
        if (targetWorker != null) {
            targetWorker.getComments().remove(c);
            remainingComments = targetWorker.getComments().stream()
                    .map(CommentDTO::from)
                    .collect(Collectors.toList());
        }

        commentRepository.delete(c);
        if (c.isFlagged()) {
            sseStreamService.broadcastAdminEvent("COMMENT_UPDATED", id);
        }

        logAdminAction(admin, "COMMENT_DELETED", Map.of("commentId", id, "workerId", targetWorker != null ? targetWorker.getId().toString() : "",
                        "content", excerpt(c.getContent())),
                "Comment deleted on worker #" + (targetWorker != null ? targetWorker.getId() : "unknown"));

        return ResponseEntity.ok().body(remainingComments);
    }

    @PatchMapping("/comments/{id}")
    @Transactional
    public ResponseEntity<CommentDTO> editComment(@PathVariable Long id, @RequestBody String content, Admin admin) {
        if (content == null || content.isBlank() || content.length() > InputLimits.COMMENT_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comment content.");
        }
        Comment comment = commentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));

        String before = comment.getContent();
        comment.setContent(content.trim());

        logAdminAction(admin, "COMMENT_EDITED", Map.of("commentId", comment.getId(), "workerId", comment.getWorker().getId().toString(),
                        "before", excerpt(before)),
                "Comment edited on worker #" + comment.getWorker().getId());

        return ResponseEntity.ok(CommentDTO.from(comment));
    }

    /** Comments flagged by the advertisers, hidden until an admin deletes or restores them; oldest flag first. */
    @GetMapping("/comments/flagged")
    @Transactional(readOnly = true)
    public List<FlaggedCommentDTO> getFlaggedComments() {
        return commentRepository.findFlagged().stream().map(FlaggedCommentDTO::from).toList();
    }

    /**
     * The flag was not justified: the comment is public again and cannot be flagged again until its author edits it.
     * Counted on the advertiser (flags restored by an admin).
     */
    @PostMapping("/comments/{id}/restore")
    @Transactional
    public CommentDTO restoreComment(@PathVariable Long id, Admin admin) {
        Comment c = commentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));
        if (!c.isFlagged()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This comment is not flagged.");
        }
        String reason = c.getFlagReason();
        c.setFlaggedAt(null);
        c.setFlagReason(null);
        c.setRejected(false);
        c.setModerationCleared(true);
        Worker worker = c.getWorker();
        worker.setCommentFlagsRejected(worker.getCommentFlagsRejected() + 1);
        commentRepository.save(c);
        workerRepository.save(worker);

        logAdminAction(admin, "COMMENT_RESTORED", worker,
                "Flagged comment restored on worker #" + worker.getId(),
                Map.of("commentId", id, "content", excerpt(c.getContent()), "flagReason", reason == null ? "" : excerpt(reason)));
        sseStreamService.broadcastAdminEvent("COMMENT_UPDATED", id);
        return CommentDTO.from(c);
    }

    /**
     * The flag was justified: the comment stays hidden for good. Kept (not deleted) so that its author can neither
     * delete it nor write another one on this profile; they can no longer edit it either.
     */
    @PostMapping("/comments/{id}/reject")
    @Transactional
    public CommentDTO rejectComment(@PathVariable Long id, Admin admin) {
        Comment c = commentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));
        if (!c.isFlagged() || c.isRejected()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This comment is not waiting for a decision.");
        }
        c.setRejected(true);
        commentRepository.save(c);
        Worker worker = c.getWorker();
        logAdminAction(admin, "COMMENT_REJECTED", worker,
                "Flagged comment refused on worker #" + worker.getId(),
                Map.of("commentId", id, "content", excerpt(c.getContent()),
                        "flagReason", c.getFlagReason() == null ? "" : excerpt(c.getFlagReason())));
        sseStreamService.broadcastAdminEvent("COMMENT_UPDATED", id);
        return CommentDTO.from(c);
    }

    // REPORTS

    @GetMapping("/reports-summary")
    @Transactional(readOnly = true)
    public ResponseEntity<List<AdminWorkerReportDTO>> getReportsSummary() {
        List<Report> allReports = reportRepository.findAll();

        Map<Worker, List<Report>> reportsByWorker = allReports.stream()
                .collect(Collectors.groupingBy(Report::getWorker));

        List<AdminWorkerReportDTO> summary = reportsByWorker.entrySet().stream()
                .map(entry -> {
                    Worker worker = entry.getKey();
                    List<Report> reports = entry.getValue();

                    // Only active (PENDING) reports are counted
                    long activeCount = reports.stream()
                            .filter(r -> r.getStatus() == ReportStatus.PENDING)
                            .count();

                    List<AdminWorkerReportDTO.ReportDetailDTO> reportDetails = reports.stream()
                            .map(AdminWorkerReportDTO.ReportDetailDTO::from)
                            .sorted(Comparator.comparing(AdminWorkerReportDTO.ReportDetailDTO::createdAt).reversed())
                            .toList();

                    return new AdminWorkerReportDTO(
                            worker.getId(),
                            worker.getUsername(),
                            worker.getEmail().getValue(),
                            worker.isBanned(),
                            worker.isLocked(),
                            activeCount,
                            reportDetails
                    );
                })
                // Profiles whose reports are all dismissed are kept: the "all reports" view still shows them
                .sorted(Comparator.comparingLong(AdminWorkerReportDTO::reportCount).reversed())
                .toList();

        return ResponseEntity.ok(summary);
    }

    @PostMapping("/reports/{reportId}/dismiss")
    @Transactional
    public ResponseEntity<?> dismissReport(@PathVariable Long reportId, Admin admin) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Report not found"));

        report.setStatus(ReportStatus.DISMISSED);
        reportRepository.save(report);

        // The reported profile is the target; the report itself (id, text) is kept with it, so the log shows what was dismissed
        String reason = report.getReason() == null ? "" : report.getReason();
        String excerpt = reason.length() > 200 ? reason.substring(0, 200) + "…" : reason;
        logAdminAction(admin, "DISMISS_REPORT", report.getWorker(),
                "Report #" + report.getId() + " dismissed: " + excerpt,
                Map.of("reportId", report.getId(), "reason", excerpt));

        // Notify the other connected admins
        sseStreamService.broadcastAdminEvent("REPORT_UPDATED", report.getId());

        return ResponseEntity.ok(AdminWorkerReportDTO.ReportDetailDTO.from(report));
    }

    // ADMINS INVITATIONS

    @PostMapping("/invite")
    @Transactional
    public ResponseEntity<?> inviteAdmin(@Valid @RequestBody AdminInvitation req, Admin admin) {
        Email email;

        if (req.email() == null || req.email().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email is required."));
        } else {
            try { email = new Email(req.email()); }
            catch (IllegalArgumentException e) { return ResponseEntity.badRequest().body(Map.of("error", "Invalid email format.")); }
        }

        // An admin needs at least one right (a super admin holds them all)
        if (!req.asSuperAdmin() && req.rights() != null && req.rights().isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Choose at least one right."));
        }

        // Only a super admin creates another super admin
        if (req.asSuperAdmin() && !admin.isSuperAdmin()) {
            log.warn("SECURITY admin {} tried to invite a super admin", admin.getId());
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Only a super admin can invite a super admin."));
        }

        // 1. Reject duplicates
        if (userRepository.findByEmail(email.getValue()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Email already taken."));
        }

        // 2. Create the admin account, locked
        Admin newAdmin = req.asSuperAdmin() ? new SuperAdmin() : new Admin();
        newAdmin.setEmail(email);
        newAdmin.setUsername(email.toString());
        newAdmin.setLocked(true); // Locked until the first password is set
        newAdmin.setPendingActivation(true);
        newAdmin.setPassword("PENDING_ACTIVATION_" + UUID.randomUUID()); // Not a valid BCrypt hash: nobody can log in with it
        newAdmin.setRights(req.asSuperAdmin() ? EnumSet.allOf(AdminRight.class)
                : req.rights() == null ? AdminRight.defaults() : req.rights());
        adminRepository.save(newAdmin);

        // 3. Send the invitation (password reset flow in invitation mode)
        passwordResetService.createTokenAndSendEmail(newAdmin, true);
        sseStreamService.broadcastAdminEvent("USERS_UPDATED", newAdmin.getId());

        // 4. Audit Log
        // Target: the new account itself, so the log shows the invited address and leads to it
        logAdminAction(admin, "INVITE_ADMIN", newAdmin,
                "Admin account pre-created with rights " + newAdmin.effectiveRights().stream().sorted().toList()
                        + "; activation email sent (password reset flow).",
                Map.of("invited_email", email.toString(), "role_assigned", newAdmin.getRole().name(),
                        "rights", newAdmin.effectiveRights().stream().sorted().map(Enum::name).toList()));

        return ResponseEntity.ok(AdminDTO.from(newAdmin));
    }

    // ADMIN LOGS

    /** Newest first. */
    @GetMapping("/logs")
    @Transactional(readOnly = true)
    public ResponseEntity<List<AdminAuditLogDTO>> getAuditLogs() {
        return ResponseEntity.ok(auditLogRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id")).stream()
                .map(AdminAuditLogDTO::from).toList());
    }

    /**
     * Acting on a client or a worker (ban, lock, delete) needs the MODERATION right; on another admin, the STAFF
     * right. Nobody can act on a super admin.
     */
    private static void requireAuthorityOver(Admin actor, VenusUser target) {
        if (target.isSuperAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A super admin cannot be modified.");
        }
        AdminRight needed = target.isAdmin() ? AdminRight.STAFF : AdminRight.MODERATION;
        if (!actor.hasRight(needed)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The " + needed + " right is required.");
        }
    }

    /** Log action of a ban / lock, named after the kind of account: UPDATE_ADMIN_STATUS, UPDATE_WORKER_STATUS… */
    private static String statusAction(VenusUser target) {
        String kind = target.isAdmin() ? "ADMIN" : target instanceof Worker ? "WORKER" : "VISITOR";
        return "UPDATE_" + kind + "_STATUS";
    }

    /** Start of a text kept in the audit log (enough to understand the action, not a full copy). */
    private static String excerpt(String text) {
        if (text == null) return "";
        return text.length() <= 200 ? text : text.substring(0, 200) + "…";
    }

    /** True if making {@code newParent} the parent of {@code zone} would create a loop. */
    private static boolean createsCycle(GeographicZone zone, GeographicZone newParent) {
        GeographicZone current = newParent;
        int depth = 0;
        while (current != null && depth++ < 100) {
            if (current.getId() != null && current.getId().equals(zone.getId())) return true;
            current = current.getParent();
        }
        return current != null;
    }

    /** Same, with a JSON snapshot kept next to a target that still exists (e.g. the report dismissed on a profile). */
    private void logAdminAction(Admin admin, String actionType, VenusUser target, String details, Map<String, ?> snapshot) {
        saveAuditEntry(admin, actionType, target, details, snapshot);
    }

    private void logAdminAction(Admin admin, String actionType, Object target, String details) {
        saveAuditEntry(admin, actionType, target, details, null);
    }

    private void saveAuditEntry(Admin admin, String actionType, Object target, String details, Map<String, ?> extraSnapshot) {
        adminAuditService.log(admin, actionType, target, details, extraSnapshot);
    }
}