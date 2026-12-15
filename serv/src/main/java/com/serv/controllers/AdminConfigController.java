package com.serv.controllers;

import com.serv.common.ConfigKey;
import com.serv.database.entities.Admin;
import com.serv.dto.SiteConfigDTO;
import com.serv.requests.admin.UpdateSiteConfig;
import com.serv.services.SseStreamService;
import com.serv.services.config.ConfigRefusedException;
import com.serv.services.config.SiteConfigAdminService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

/** The site's mail server, SMS provider and contact settings (Settings tab), for the admins with the SITE right. */
@RestController
@RequiredArgsConstructor
@RequestMapping("/admin/config")
@PreAuthorize("hasAnyRole('ADMIN', 'SUPER_ADMIN')")
public class AdminConfigController {

    private final SiteConfigAdminService config;
    private final SseStreamService sse;

    @GetMapping
    public SiteConfigDTO read() {
        return config.read();
    }

    /** Checks the values (the mail server or SMS provider must accept them), then saves the whole group. */
    @PutMapping("/{group}")
    public SiteConfigDTO save(@PathVariable ConfigKey.Group group, @Valid @RequestBody UpdateSiteConfig req, Admin admin) {
        config.save(group, req.values(), req.password(), admin);
        sse.broadcastAdminEvent("SETTINGS_UPDATED", "");
        return config.read();
    }

    /** Back to the server's own configuration. */
    @PostMapping("/{group}/reset")
    public SiteConfigDTO reset(@PathVariable ConfigKey.Group group, @Valid @RequestBody UpdateSiteConfig req, Admin admin) {
        config.reset(group, req.password(), admin);
        sse.broadcastAdminEvent("SETTINGS_UPDATED", "");
        return config.read();
    }

    /** Sends an email to the admin's own address with these values, before saving them. */
    @PostMapping("/mail-test")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendTestMail(@Valid @RequestBody UpdateSiteConfig req, Admin admin) {
        config.sendTestMail(req.values(), admin);
    }

    @ExceptionHandler(ConfigRefusedException.class)
    public ResponseEntity<Map<String, Object>> refused(ConfigRefusedException e) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("error", "Configuration refused.");
        body.put("reason", e.getReason());
        if (e.getField() != null) body.put("field", e.getField());
        return ResponseEntity.status(e.getStatus()).body(body);
    }
}
