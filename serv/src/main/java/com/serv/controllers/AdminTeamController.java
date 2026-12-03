package com.serv.controllers;

import com.serv.common.AdminRight;
import com.serv.database.entities.Admin;
import com.serv.database.repositories.AdminRepository;
import com.serv.dto.AdminDTO;
import com.serv.requests.admin.AdminRightsUpdate;
import com.serv.services.AdminAuditService;
import com.serv.services.SseStreamService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The admin team (Administration tab): every admin sees it; changing rights needs the STAFF right
 * ({@code SecurityConfig}). A super admin's rights never change, and nobody changes their own.
 */
@RestController
@RequestMapping("/admin/admins")
@RequiredArgsConstructor
public class AdminTeamController {

    /** Sent to the admins: the team changed; the admin whose id it carries reloads their own rights. */
    public static final String ADMINS_UPDATED_EVENT = "ADMINS_UPDATED";

    private final AdminRepository adminRepository;
    private final AdminAuditService audit;
    private final SseStreamService sse;

    /** Super admins first, then by email. */
    @GetMapping
    @Transactional(readOnly = true)
    public List<AdminDTO> list() {
        return adminRepository.findAll().stream()
                .sorted(Comparator.comparing((Admin a) -> !a.isSuperAdmin()).thenComparing(a -> a.getEmail().getValue()))
                .map(a -> AdminDTO.from(a, sse.isAdminOnline(a.getId())))
                .toList();
    }

    @PutMapping("/{id}/rights")
    @Transactional
    public AdminDTO updateRights(@PathVariable UUID id, @Valid @RequestBody AdminRightsUpdate body, Admin actor) {
        Admin target = adminRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Admin not found"));
        if (target.isSuperAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "A super admin holds every right.");
        }
        if (target.getId().equals(actor.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "An admin cannot change their own rights.");
        }
        List<AdminRight> before = target.effectiveRights().stream().sorted().toList();
        EnumSet<AdminRight> rights = body.rights().isEmpty() ? EnumSet.noneOf(AdminRight.class) : EnumSet.copyOf(body.rights());
        target.setRights(rights);
        adminRepository.save(target);
        List<AdminRight> after = target.effectiveRights().stream().sorted().toList();
        if (!before.equals(after)) {
            Map<String, Object> change = new LinkedHashMap<>();
            change.put("from", before);
            change.put("to", after);
            audit.log(actor, "ADMIN_RIGHTS_UPDATED", target, "Rights: " + before + " -> " + after,
                    Map.of("changes", Map.of("RIGHTS", change)));
            sse.broadcastAdminEvent(ADMINS_UPDATED_EVENT, target.getId());
        }
        return AdminDTO.from(target, sse.isAdminOnline(target.getId()));
    }
}
