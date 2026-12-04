package com.serv.services;

import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.database.entities.AdminConversation;
import com.serv.database.repositories.AdminConversationRepository;
import com.serv.database.repositories.UserRepository;
import com.serv.dto.AdminConversationDTO;
import com.serv.requests.AdminNewConversation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Private conversations between two admins: only the two of them can read or answer (any other id gives 404),
 * they never reach the shared support inbox. The audit log records that a conversation started, never its content.
 * Like a chat app, two admins share one thread: writing to an admin adds to it, and a new one starts only when it
 * is full (the full one is then left out of the list).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminConversationService {

    /** Account stream event: one of the admin's conversations changed (its id as data). */
    public static final String EVENT = "admin-conversation-update";
    private static final String NOT_FOUND = "Conversation not found";

    private final AdminConversationRepository conversations;
    private final UserRepository userRepository;
    private final AbuseProtectionService abuseProtection;
    private final AdminAuditService adminAuditService;
    private final SseStreamService sseStreamService;

    @Transactional(readOnly = true)
    public List<AdminConversationDTO> mine(Admin admin) {
        // Latest first: one thread per admin (an admin whose account was deleted: each conversation apart)
        java.util.Set<Object> seen = new java.util.HashSet<>();
        return conversations.findMine(admin.getId()).stream()
                .filter(c -> seen.add(c.otherThan(admin.getId()) != null ? c.otherThan(admin.getId()).getId() : c.getId()))
                .map(c -> AdminConversationDTO.summary(c, admin.getId())).toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(Admin admin) {
        return conversations.countUnread(admin.getId());
    }

    @Transactional(readOnly = true)
    public AdminConversationDTO one(Admin admin, Long id) {
        return AdminConversationDTO.detail(findMine(admin, id), admin.getId());
    }

    @Transactional
    public AdminConversationDTO start(Admin admin, AdminNewConversation request) {
        if (request.recipientId().equals(admin.getId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Write to another admin");
        }
        Admin recipient = userRepository.findById(request.recipientId())
                .filter(u -> u instanceof Admin).map(u -> (Admin) u)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Admin not found"));
        if (recipient.isBanned()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This admin is banned");
        }
        requireRateLimit(admin);
        String message = request.message().trim();
        AdminConversation current = conversations.findBetween(admin.getId(), recipient.getId()).stream()
                .findFirst().orElse(null);
        if (current != null && current.getMessages().size() < InputLimits.SUPPORT_MESSAGES_PER_TICKET_MAX) {
            current.add(admin, message);
            current.markReadBy(admin.getId());
            conversations.save(current);
            notifyBoth(current);
            return AdminConversationDTO.detail(current, admin.getId());
        }
        if (current != null) {
            // Full: left out of the list from now on, so nothing stays unread in it
            current.markReadBy(admin.getId());
            current.markReadBy(recipient.getId());
        }
        String subject = request.subject() == null ? "" : request.subject().trim();
        AdminConversation conversation = new AdminConversation(admin, recipient, subject);
        conversation.add(admin, message);
        conversations.save(conversation);
        // Who wrote to whom, never what (the conversation is private)
        adminAuditService.log(admin, "ADMIN_CONVERSATION_START", recipient,
                "Private conversation #" + conversation.getId() + " started", Map.of("conversationId", conversation.getId()));
        log.info("ADMIN private conversation {} started by {} with {}", conversation.getId(), admin.getId(), recipient.getId());
        notifyBoth(conversation);
        return AdminConversationDTO.detail(conversation, admin.getId());
    }

    @Transactional
    public AdminConversationDTO reply(Admin admin, Long id, String content) {
        AdminConversation conversation = findMine(admin, id);
        if (conversation.otherThan(admin.getId()) == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The other admin's account was deleted");
        }
        if (conversation.getMessages().size() >= InputLimits.SUPPORT_MESSAGES_PER_TICKET_MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This conversation is full, open a new one");
        }
        requireRateLimit(admin);
        conversation.add(admin, content.trim());
        conversation.markReadBy(admin.getId());
        conversations.save(conversation);
        notifyBoth(conversation);
        return AdminConversationDTO.detail(conversation, admin.getId());
    }

    @Transactional
    public void markRead(Admin admin, Long id) {
        AdminConversation conversation = findMine(admin, id);
        if (conversation.isUnreadBy(admin.getId())) {
            conversation.markReadBy(admin.getId());
            conversations.save(conversation);
            sseStreamService.emitEvent(admin.getId(), EVENT, conversation.getId());
        }
    }

    /**
     * An admin's account is deleted: the other admin keeps the history, read-only, signed with the name the
     * deleted admin had at that moment (while the account exists, names are read from it).
     */
    @Transactional
    public void detach(Admin admin) {
        UUID adminId = admin.getId();
        String name = AdminConversation.nameOf(admin);
        conversations.clearMessageAuthor(adminId, name);
        conversations.clearStarter(adminId, name);
        conversations.clearRecipient(adminId, name);
        conversations.deleteAll(conversations.findOrphans());
    }

    private AdminConversation findMine(Admin admin, Long id) {
        return conversations.findById(id).filter(c -> c.isParticipant(admin.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, NOT_FOUND));
    }

    private void requireRateLimit(Admin admin) {
        if (!abuseProtection.trySupportMessage(admin.getId())) {
            log.warn("SECURITY admin message rate limit reached by account {}", admin.getId());
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many messages, try again later");
        }
    }

    private void notifyBoth(AdminConversation conversation) {
        if (conversation.getStarter() != null) sseStreamService.emitEvent(conversation.getStarter().getId(), EVENT, conversation.getId());
        if (conversation.getRecipient() != null) sseStreamService.emitEvent(conversation.getRecipient().getId(), EVENT, conversation.getId());
    }
}
