package com.serv.services.admin;

import com.serv.common.AdminRight;
import com.serv.common.ApiException;
import com.serv.database.entities.*;
import com.serv.database.repositories.AdminRepository;
import com.serv.database.repositories.CertificationRequestRepository;
import com.serv.database.repositories.UserRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.AdminDTO;
import com.serv.dto.AdminUserDTO;
import com.serv.dto.WorkerFullProfileDTO;
import com.serv.requests.admin.AdminInvitation;
import com.serv.requests.admin.UpdateWorkerDays;
import com.serv.requests.admin.UpdateWorkerStatus;
import com.serv.services.AdminAuditService;
import com.serv.services.CityAlertService;
import com.serv.services.PasswordResetService;
import com.serv.services.SseStreamService;
import com.serv.services.UserCleanupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Accounts seen by the admins (users tab): the list, ban and lock, deletion, the advertisers' days, and the
 * invitation of new admins. Acting on an account is refined by its kind (see {@link #requireAuthorityOver}).
 * Each change is written in the audit log and pushed live to the other admins (and to the account concerned).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAccountService {

    private final UserRepository userRepository;
    private final WorkerRepository workerRepository;
    private final AdminRepository adminRepository;
    private final CertificationRequestRepository certificationRequestRepository;
    private final UserCleanupService userCleanupService;
    private final PasswordResetService passwordResetService;
    private final CityAlertService cityAlertService;
    private final SseStreamService sse;
    private final AdminAuditService audit;

    /** Every account, with the date of the advertisers' certification request and whether an admin is online. */
    @Transactional(readOnly = true)
    public List<AdminUserDTO> users() {
        Map<UUID, String> requestDates = certificationRequestRepository.findAll().stream()
                .filter(req -> req.getWorker() != null && req.getCreatedAt() != null)
                .collect(Collectors.toMap(req -> req.getWorker().getId(), req -> req.getCreatedAt().toString(),
                        (first, other) -> first));
        return userRepository.findAll().stream()
                .map(user -> AdminUserDTO.from(user, user instanceof Worker w ? requestDates.get(w.getId()) : null,
                        sse.isAdminOnline(user.getId())))
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkerFullProfileDTO workerProfile(UUID workerId) {
        return WorkerFullProfileDTO.from(workerRepository.findByIdWithPhotos(workerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found")));
    }

    /**
     * Deletes the account and all its data; its sessions end at once. Never the admin's own account. An advertiser's
     * account is closed instead (identity documents kept, see UserCleanupService.closeWorker); closing it again
     * changes nothing.
     */
    @Transactional
    public void delete(UUID id, Admin admin) {
        VenusUser user = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getId().equals(admin.getId())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "An admin cannot suppress himself");
        }
        requireAuthorityOver(admin, user);

        if (user instanceof Worker worker) {
            if (worker.isClosed()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Account already closed.");
            userCleanupService.closeWorker(worker);
            audit.log(admin, "CLOSE_USER", worker, "Advertiser account closed (identity documents kept)", null);
            sse.broadcastAdminEvent("USERS_UPDATED", id);
            sse.endSession(id);
            return;
        }
        userCleanupService.deleteUserCompletely(user);

        audit.log(admin, "DELETE_USER", Map.of("userId", id.toString(), "role", user.getRole().name(),
                "username", String.valueOf(user.getUsername())), "Account deleted " + user.getEmail(), null);
        sse.broadcastAdminEvent("USERS_UPDATED", id);
        sse.endSession(id);
    }

    /** Ban and / or lock (null: unchanged). A banned account, or a locked admin, is logged out at once. */
    @Transactional
    public AdminUserDTO updateStatus(UUID id, UpdateWorkerStatus req, Admin admin) {
        VenusUser target = userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        if (target.getId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An admin cannot change his own status.");
        }
        requireAuthorityOver(admin, target);
        if (target instanceof Worker w && w.isClosed()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Closed account.");
        }

        StringBuilder changes = new StringBuilder();
        if (req.locked() != null) {
            target.setLocked(req.locked());
            changes.append("Locked: ").append(req.locked()).append(" ");
        }
        if (req.banned() != null) {
            target.setBanned(req.banned());
            changes.append("Banned: ").append(req.banned()).append(" ");
        }
        VenusUser saved = userRepository.save(target);
        audit.log(admin, statusAction(target), target, "Status updated -> " + changes.toString().trim(), null);

        // Live updates: the other admins refresh their table, the advertiser sees the change (or is logged out)
        sse.broadcastAdminEvent("USERS_UPDATED", saved.getId());
        if (saved.isBanned() || (saved.isAdmin() && saved.isLocked())) {
            // A locked admin cannot use the site either (see VenusJwtAuthenticationConverter)
            sse.endSession(saved.getId());
        } else if (saved instanceof Worker worker) {
            sse.emitEvent(worker.getId(), "account-update", WorkerFullProfileDTO.from(worker));
            // Public again (unbanned, unlocked) in a zone where it was never announced: city alerts
            cityAlertService.checkArrival(worker.getId());
        }
        return AdminUserDTO.from(saved, sse.isAdminOnline(saved.getId()));
    }

    /** Days left to an advertiser, set by hand (with the reason, in the audit log). */
    @Transactional
    public WorkerFullProfileDTO updateDays(UpdateWorkerDays req, Admin admin) {
        Worker worker = workerRepository.findById(req.workerId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Worker not found"));
        int oldDays = worker.getRemainingDaysCredit() != null ? worker.getRemainingDaysCredit() : 0;
        worker.setRemainingDaysCredit(req.newDaysValue());
        Worker saved = workerRepository.save(worker);
        audit.log(admin, "UPDATE_CREDIT_DAYS", worker,
                String.format("Days modified: %d -> %d | Cause: %s", oldDays, req.newDaysValue(), req.reason()), null);
        return WorkerFullProfileDTO.from(saved);
    }

    /**
     * Pre-creates a locked admin account and sends the invitation (the password reset flow in invitation mode):
     * the account opens when its first password is set. Only a super admin invites another super admin.
     */
    @Transactional
    public AdminDTO invite(AdminInvitation req, Admin admin) {
        if (req.email() == null || req.email().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Email is required.");
        }
        Email email;
        try {
            email = new Email(req.email());
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid email format.");
        }
        // An admin needs at least one right (a super admin holds them all)
        if (!req.asSuperAdmin() && req.rights() != null && req.rights().isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Choose at least one right.");
        }
        if (req.asSuperAdmin() && !admin.isSuperAdmin()) {
            log.warn("SECURITY admin {} tried to invite a super admin", admin.getId());
            throw new ApiException(HttpStatus.FORBIDDEN, "Only a super admin can invite a super admin.");
        }
        if (userRepository.findByEmail(email.getValue()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already taken.");
        }

        Admin invited = req.asSuperAdmin() ? new SuperAdmin() : new Admin();
        invited.setEmail(email);
        invited.setUsername(email.toString());
        invited.setLocked(true); // Locked until the first password is set
        invited.setPendingActivation(true);
        invited.setPassword("PENDING_ACTIVATION_" + UUID.randomUUID()); // Not a valid BCrypt hash: nobody can log in with it
        invited.setRights(req.asSuperAdmin() ? EnumSet.allOf(AdminRight.class)
                : req.rights() == null ? AdminRight.defaults() : req.rights());
        adminRepository.save(invited);

        passwordResetService.createTokenAndSendEmail(invited, true);
        sse.broadcastAdminEvent("USERS_UPDATED", invited.getId());

        // Target: the new account itself, so the log shows the invited address and leads to it
        audit.log(admin, "INVITE_ADMIN", invited,
                "Admin account pre-created with rights " + invited.effectiveRights().stream().sorted().toList()
                        + "; activation email sent (password reset flow).",
                Map.of("invited_email", email.toString(), "role_assigned", invited.getRole().name(),
                        "rights", invited.effectiveRights().stream().sorted().map(Enum::name).toList()));
        return AdminDTO.from(invited);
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
}
