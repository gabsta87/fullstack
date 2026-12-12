package com.serv.services;

import com.serv.database.entities.*;
import com.serv.database.repositories.AdminAuditLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Writes the admin audit log (every admin action, shown in the dashboard's "Logs" tab)
 * and tells the connected admins that it changed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuditService {

    public static final String AUDIT_LOG_UPDATED_EVENT = "AUDIT_LOG_UPDATED";

    private final AdminAuditLogRepository auditLogRepository;
    private final SseStreamService sseStreamService;
    private final ObjectMapper objectMapper;

    /**
     * @param target        the account, zone, service or legal text acted upon, or a {@code Map} snapshot
     *                      of something deleted
     * @param extraSnapshot optional JSON snapshot kept next to a target that still exists
     */
    public void log(Admin admin, String actionType, Object target, String details, Map<String, ?> extraSnapshot) {
        // Full details (may contain personal data) stay in the audit table; the log only keeps who did what.
        log.info("ADMIN {} by admin {}{}", actionType, admin.getId(),
                target instanceof VenusUser u ? " on account " + u.getId() : "");
        AdminAuditLog entry = new AdminAuditLog();
        entry.setAdmin(admin);
        entry.setActionType(actionType);
        entry.setDetails(details);
        entry.setCreatedAt(LocalDateTime.now());

        switch (target) {
            case VenusUser venusUser -> entry.setTarget(venusUser);
            case GeographicZone geographicZone -> entry.setTarget(geographicZone);
            case com.serv.database.entities.Service service -> entry.setTarget(service);
            case LegalText legalText -> entry.setTarget(legalText);
            // Snapshot of something deleted, stored in a JSON column: always serialized, never built by hand
            case Map<?, ?> snapshot -> entry.setTarget(objectMapper.writeValueAsString(snapshot));
            default -> throw new IllegalArgumentException("Unsupported audit target: " + target.getClass().getSimpleName());
        }
        if (extraSnapshot != null) entry.setTarget(objectMapper.writeValueAsString(extraSnapshot));

        auditLogRepository.save(entry);
        sseStreamService.broadcastAdminEvent(AUDIT_LOG_UPDATED_EVENT, actionType);
    }

    /** Start of a text kept in the audit log (enough to understand the action, not a full copy). */
    public static String excerpt(String text) {
        if (text == null) return "";
        return text.length() <= 200 ? text : text.substring(0, 200) + "…";
    }
}
