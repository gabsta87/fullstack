package com.serv.controllers;

import com.serv.database.entities.Admin;
import com.serv.dto.AdminConversationDTO;
import com.serv.requests.AdminNewConversation;
import com.serv.requests.SupportMessageRequest;
import com.serv.services.AdminConversationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** Private conversations between admins, on their account page (every admin, whatever their rights). */
@RestController
@RequestMapping("/account/admin/conversations")
@RequiredArgsConstructor
public class AdminConversationController {

    private final AdminConversationService service;

    @GetMapping
    public List<AdminConversationDTO> mine(Admin admin) {
        return service.mine(admin);
    }

    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(Admin admin) {
        return Map.of("count", service.unreadCount(admin));
    }

    @PostMapping
    public AdminConversationDTO start(@Valid @RequestBody AdminNewConversation body, Admin admin) {
        return service.start(admin, body);
    }

    @GetMapping("/{id}")
    public AdminConversationDTO one(@PathVariable Long id, Admin admin) {
        return service.one(admin, id);
    }

    @PostMapping("/{id}/messages")
    public AdminConversationDTO reply(@PathVariable Long id, @Valid @RequestBody SupportMessageRequest body, Admin admin) {
        return service.reply(admin, id, body.content());
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> read(@PathVariable Long id, Admin admin) {
        service.markRead(admin, id);
        return ResponseEntity.noContent().build();
    }
}
