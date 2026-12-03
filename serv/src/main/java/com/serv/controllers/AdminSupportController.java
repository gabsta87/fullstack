package com.serv.controllers;

import com.serv.requests.AdminNewSupportTicket;

import com.serv.common.TicketStatus;
import com.serv.database.entities.Admin;
import com.serv.dto.AdminSupportTicketDTO;
import com.serv.dto.PendingCountsDTO;
import com.serv.requests.AdminNewSupportTicket;
import com.serv.requests.SupportMessageRequest;
import com.serv.services.SupportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Support messages, admin side: the inbox, replies, and the dashboard's "to handle" counters. */
@RestController
@RequestMapping("/admin")
@RequiredArgsConstructor
public class AdminSupportController {

    private final SupportService supportService;

    /**
     * @param status PENDING (waiting for an admin, default), HANDLED or ALL
     * @param q      optional search: user name, email or id, ticket number, subject
     * @param admin  optional: only the conversations where this admin wrote
     */
    @GetMapping("/support/tickets")
    public List<AdminSupportTicketDTO> inbox(@RequestParam(defaultValue = "PENDING") TicketStatus.Filter status,
                                             @RequestParam(required = false) String q,
                                             @RequestParam(required = false) java.util.UUID admin) {
        return supportService.inbox(status, q, admin);
    }

    /** A conversation started by the admin with a visitor or an advertiser. */
    @PostMapping("/support/tickets")
    public AdminSupportTicketDTO.Detail start(@Valid @RequestBody AdminNewSupportTicket body, Admin admin) {
        return supportService.adminStart(admin, body);
    }

    @GetMapping("/support/tickets/{ticketId}")
    public AdminSupportTicketDTO.Detail ticket(@PathVariable Long ticketId) {
        return supportService.detail(ticketId);
    }

    @PostMapping("/support/tickets/{ticketId}/messages")
    public AdminSupportTicketDTO.Detail reply(@PathVariable Long ticketId, @Valid @RequestBody SupportMessageRequest body,
                                              Admin admin) {
        return supportService.adminReply(admin, ticketId, body.content());
    }

    @PostMapping("/support/tickets/{ticketId}/close")
    public AdminSupportTicketDTO.Detail close(@PathVariable Long ticketId, Admin admin) {
        return supportService.close(admin, ticketId);
    }

    @PostMapping("/support/tickets/{ticketId}/reopen")
    public AdminSupportTicketDTO.Detail reopen(@PathVariable Long ticketId, Admin admin) {
        return supportService.reopen(admin, ticketId);
    }

    /** Messages, certifications and reports waiting for an admin (dashboard badges). */
    @GetMapping("/pending-counts")
    public PendingCountsDTO pendingCounts() {
        return supportService.pendingCounts();
    }
}
