package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.database.repositories.AdminAuditLogRepository;
import com.serv.dto.AdminAuditLogDTO;
import com.serv.dto.SettingDTO;
import com.serv.requests.admin.UpdateSettings;
import com.serv.services.AdminAuditService;
import com.serv.services.SettingsService;
import com.serv.services.SseStreamService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * What every admin page shares: the live event stream, the site settings and the audit log. The other admin
 * endpoints sit with their tab: AdminAccountController, AdminCertificationController, AdminCatalogController,
 * AdminModerationController, AdminLegalController, AdminTeamController, AdminSupportController. The rights needed
 * per URL are set in SecurityConfig.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminController {

    private final SseStreamService sse;
    private final SettingsService settingsService;
    private final AdminAuditService audit;
    private final AdminAuditLogRepository auditLogRepository;

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(Admin admin) {
        return sse.createAdminStream(admin.getId());
    }

    @GetMapping("/settings")
    public List<SettingDTO> getSettings() {
        return settingsService.all();
    }

    /** Saves the values that changed (each one, old and new, in the audit log). */
    @PutMapping("/settings")
    @Transactional
    public List<SettingDTO> updateSettings(@Valid @RequestBody UpdateSettings req, Admin admin) {
        var changed = settingsService.update(req.values(), admin.getId());
        if (!changed.isEmpty()) {
            Map<String, Object> changes = new LinkedHashMap<>();
            changed.forEach((key, values) -> changes.put(key.name(), Map.of("from", values[0], "to", values[1])));
            String details = changed.entrySet().stream()
                    .map(e -> e.getKey().name() + ": " + e.getValue()[0] + " -> " + e.getValue()[1])
                    .collect(Collectors.joining(", "));
            audit.log(admin, "SETTINGS_UPDATED", Map.of("type", "SETTINGS", "changes", changes),
                    "Settings updated: " + details, null);
            sse.broadcastAdminEvent("SETTINGS_UPDATED", "");
        }
        return settingsService.all();
    }

    /** The audit log, newest first. */
    @GetMapping("/logs")
    @Transactional(readOnly = true)
    public List<AdminAuditLogDTO> getAuditLogs() {
        return auditLogRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id")).stream()
                .map(AdminAuditLogDTO::from).toList();
    }
}
