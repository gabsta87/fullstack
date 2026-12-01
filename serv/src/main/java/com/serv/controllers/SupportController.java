package com.serv.controllers;

import com.serv.database.entities.VenusUser;
import com.serv.dto.SupportTicketDTO;
import com.serv.requests.NewSupportTicket;
import com.serv.requests.SupportMessageRequest;
import com.serv.services.SupportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Support messages, user side: visitors and advertisers write to the admins
 * (admins are refused by {@code SecurityConfig}, they answer from {@link AdminSupportController}).
 */
@RestController
@RequestMapping("/account/support")
@RequiredArgsConstructor
public class SupportController {

    private final SupportService supportService;

    @GetMapping("/tickets")
    public List<SupportTicketDTO> myTickets(VenusUser user) {
        return supportService.myTickets(user.getId());
    }

    @PostMapping("/tickets")
    public ResponseEntity<SupportTicketDTO> create(@Valid @RequestBody NewSupportTicket body, VenusUser user) {
        return ResponseEntity.status(HttpStatus.CREATED).body(supportService.create(user, body));
    }

    @GetMapping("/tickets/{ticketId}")
    public SupportTicketDTO ticket(@PathVariable Long ticketId, VenusUser user) {
        return supportService.myTicket(user.getId(), ticketId);
    }

    @PostMapping("/tickets/{ticketId}/messages")
    public SupportTicketDTO reply(@PathVariable Long ticketId, @Valid @RequestBody SupportMessageRequest body, VenusUser user) {
        return supportService.reply(user.getId(), ticketId, body.content());
    }

    @PostMapping("/tickets/{ticketId}/read")
    public ResponseEntity<Void> markRead(@PathVariable Long ticketId, VenusUser user) {
        supportService.markRead(user.getId(), ticketId);
        return ResponseEntity.noContent().build();
    }

    /** Tickets with an admin reply the user has not opened yet (badge on the "Contact us" button). */
    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount(VenusUser user) {
        return Map.of("count", supportService.unreadCount(user.getId()));
    }
}
