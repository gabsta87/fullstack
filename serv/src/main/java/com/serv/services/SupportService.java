package com.serv.services;

import com.serv.common.CertificationStatus;
import com.serv.common.InputLimits;
import com.serv.common.ReportStatus;
import com.serv.common.TicketStatus;
import com.serv.database.entities.Admin;
import com.serv.database.entities.SupportTicket;
import com.serv.database.entities.VenusUser;
import com.serv.database.repositories.*;
import com.serv.dto.AdminSupportTicketDTO;
import com.serv.dto.PendingCountsDTO;
import com.serv.dto.SupportTicketDTO;
import com.serv.requests.AdminNewSupportTicket;
import com.serv.requests.NewSupportTicket;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Support messages between users (visitors and advertisers) and the admins.
 * <p>
 * A ticket is a conversation: the user opens it with a subject and a first message, then both sides
 * write in it. It waits for an admin ({@link TicketStatus#OPEN}) whenever the user wrote last, until an
 * admin replies ({@code ANSWERED}) or marks it as handled ({@code CLOSED}).
 * <p>
 * Users only ever see their own tickets (any other id answers "not found"), and replies are signed by
 * the support team; admins see which admin answered.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupportService {

    /** Admin SSE event: the inbox and the pending counters changed. */
    public static final String ADMIN_EVENT = "SUPPORT_UPDATED";
    /** User SSE event: one of the user's tickets changed (admin reply, closed, reopened). */
    public static final String USER_EVENT = "support-update";

    private static final String TICKET_NOT_FOUND = "Ticket not found";

    private final SupportTicketRepository ticketRepository;
    private final SupportMessageRepository messageRepository;
    private final CertificationRequestRepository certificationRequestRepository;
    private final ReportRepository reportRepository;
    private final com.serv.database.repositories.CommentRepository commentRepository;
    private final com.serv.database.repositories.AgeVerificationRepository ageVerificationRepository;
    private final WorkerRepository workerRepository;
    private final UserRepository userRepository;
    private final AbuseProtectionService abuseProtection;
    private final SseStreamService sseStreamService;
    private final AdminAuditService adminAuditService;

    // ── User side ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<SupportTicketDTO> myTickets(UUID userId) {
        return ticketRepository.findByAuthorIdOrderByLastMessageAtDescIdDesc(userId).stream()
                .map(SupportTicketDTO::summary)
                .toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return ticketRepository.countByAuthorIdAndUnreadByUserTrue(userId);
    }

    @Transactional(readOnly = true)
    public SupportTicketDTO myTicket(UUID userId, Long ticketId) {
        return SupportTicketDTO.withMessages(findOwn(userId, ticketId));
    }

    @Transactional
    public SupportTicketDTO create(VenusUser caller, NewSupportTicket request) {
        VenusUser author = userRepository.findById(caller.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));

        if (ticketRepository.countByAuthorIdAndStatus(author.getId(), TicketStatus.OPEN) >= InputLimits.SUPPORT_OPEN_TICKETS_MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Too many open tickets");
        }
        requireRateLimit(author.getId());

        SupportTicket ticket = new SupportTicket(author, request.subject().trim());
        ticket.addUserMessage(request.message().trim());
        ticketRepository.save(ticket);

        log.info("SUPPORT ticket {} opened by account {}", ticket.getId(), author.getId());
        sseStreamService.broadcastAdminEvent(ADMIN_EVENT, ticket.getId());
        return SupportTicketDTO.withMessages(ticket);
    }

    @Transactional
    public SupportTicketDTO reply(UUID userId, Long ticketId, String content) {
        SupportTicket ticket = findOwn(userId, ticketId);
        requireRoomFor(ticket);
        requireRateLimit(userId);

        ticket.addUserMessage(content.trim());
        ticket.setUnreadByUser(false); // writing means the user has read the conversation
        ticketRepository.save(ticket);

        log.info("SUPPORT ticket {}: new message from account {}", ticket.getId(), userId);
        sseStreamService.broadcastAdminEvent(ADMIN_EVENT, ticket.getId());
        return SupportTicketDTO.withMessages(ticket);
    }

    /** The user opened the ticket: the admin's reply is no longer "new". */
    @Transactional
    public void markRead(UUID userId, Long ticketId) {
        SupportTicket ticket = findOwn(userId, ticketId);
        if (ticket.isUnreadByUser()) {
            ticket.setUnreadByUser(false);
            ticketRepository.save(ticket);
        }
    }

    private SupportTicket findOwn(UUID userId, Long ticketId) {
        return ticketRepository.findByIdAndAuthorId(ticketId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, TICKET_NOT_FOUND));
    }

    private void requireRateLimit(UUID userId) {
        if (!abuseProtection.trySupportMessage(userId)) {
            log.warn("SECURITY support message rate limit reached by account {}", userId);
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many messages, try again later");
        }
    }

    private void requireRoomFor(SupportTicket ticket) {
        if (messageRepository.countByTicketId(ticket.getId()) >= InputLimits.SUPPORT_MESSAGES_PER_TICKET_MAX) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This conversation is full, open a new one");
        }
    }

    // ── Admin side ───────────────────────────────────────────────────────────

    /**
     * The admin inbox, oldest conversation first (by last message).
     *
     * @param search optional text matched (case-insensitive) against the user's name, email and id,
     *               the ticket number and the subject
     * @param writtenBy optional admin: only the conversations where they wrote
     */
    @Transactional(readOnly = true)
    public List<AdminSupportTicketDTO> inbox(TicketStatus.Filter filter, String search, UUID writtenBy) {
        String query = normalizeSearch(search);
        Set<TicketStatus> statuses = switch (filter) {
            case PENDING -> EnumSet.of(TicketStatus.OPEN);
            case HANDLED -> EnumSet.of(TicketStatus.ANSWERED, TicketStatus.CLOSED);
            case ALL -> EnumSet.allOf(TicketStatus.class);
        };
        Set<Long> written = writtenBy == null ? null : new java.util.HashSet<>(messageRepository.findTicketIdsWrittenBy(writtenBy));
        List<SupportTicket> tickets = ticketRepository.findByStatusInOrderByLastMessageAtAscIdAsc(statuses).stream()
                .filter(t -> written == null || written.contains(t.getId()))
                .filter(t -> query == null || matches(t, query))
                .toList();
        return toAdminDtos(tickets);
    }

    @Transactional(readOnly = true)
    public AdminSupportTicketDTO.Detail detail(Long ticketId) {
        return detailOf(findAny(ticketId));
    }

    @Transactional
    public AdminSupportTicketDTO.Detail adminReply(Admin admin, Long ticketId, String content) {
        SupportTicket ticket = findAny(ticketId);
        requireRoomFor(ticket);
        ticket.addAdminReply(admin, content.trim());
        ticketRepository.save(ticket);
        audit(admin, "SUPPORT_REPLY", ticket, "Reply to ticket #" + ticket.getId() + ": " + ticket.getSubject());
        notifyBothSides(ticket);
        return detailOf(ticket);
    }

    /**
     * An admin writes first to a visitor or an advertiser: the conversation appears in their messages, unread, like an
     * answer. Admins are not reached this way.
     */
    @Transactional
    public AdminSupportTicketDTO.Detail adminStart(Admin admin, AdminNewSupportTicket request) {
        VenusUser user = userRepository.findById(request.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        if (user.isAdmin()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins are not reached through the support messages.");
        }
        SupportTicket ticket = new SupportTicket(user, request.subject().trim());
        ticket.addAdminReply(admin, request.message().trim());
        ticketRepository.save(ticket);
        audit(admin, "SUPPORT_START", ticket, "Message to the account, ticket #" + ticket.getId() + ": " + ticket.getSubject());
        notifyBothSides(ticket);
        return detailOf(ticket);
    }

    /** Handled without a reply (e.g. a thank-you message): leaves the "to handle" list. */
    @Transactional
    public AdminSupportTicketDTO.Detail close(Admin admin, Long ticketId) {
        SupportTicket ticket = findAny(ticketId);
        if (ticket.getStatus() != TicketStatus.CLOSED) {
            ticket.close(admin);
            ticketRepository.save(ticket);
            audit(admin, "SUPPORT_CLOSE", ticket, "Ticket #" + ticket.getId() + " marked as handled: " + ticket.getSubject());
            notifyBothSides(ticket);
        }
        return detailOf(ticket);
    }

    /** Back to the "to handle" list. */
    @Transactional
    public AdminSupportTicketDTO.Detail reopen(Admin admin, Long ticketId) {
        SupportTicket ticket = findAny(ticketId);
        if (ticket.getStatus() != TicketStatus.OPEN) {
            ticket.reopen();
            ticketRepository.save(ticket);
            audit(admin, "SUPPORT_REOPEN", ticket, "Ticket #" + ticket.getId() + " reopened: " + ticket.getSubject());
            notifyBothSides(ticket);
        }
        return detailOf(ticket);
    }

    /** Dashboard badges: what the admins still have to handle. */
    @Transactional(readOnly = true)
    public PendingCountsDTO pendingCounts() {
        return PendingCountsDTO.of(
                ticketRepository.countByStatus(TicketStatus.OPEN),
                certificationRequestRepository.countByStatus(CertificationStatus.PENDING_APPROVAL),
                reportRepository.countByStatus(ReportStatus.PENDING),
                workerRepository.countMinorsNotBanned(java.time.LocalDate.now().minusYears(18)),
                commentRepository.countByFlaggedAtIsNotNullAndRejectedFalse(),
                ageVerificationRepository.countByStatus(CertificationStatus.PENDING_APPROVAL));
    }

    private SupportTicket findAny(Long ticketId) {
        return ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, TICKET_NOT_FOUND));
    }

    private AdminSupportTicketDTO.Detail detailOf(SupportTicket ticket) {
        List<SupportTicket> ofUser = ticketRepository.findByAuthorIdOrderByLastMessageAtAscIdAsc(ticket.getAuthor().getId());
        List<AdminSupportTicketDTO> dtos = toAdminDtos(ofUser);
        AdminSupportTicketDTO self = dtos.stream().filter(d -> d.id().equals(ticket.getId())).findFirst()
                .orElseGet(() -> toAdminDtos(List.of(ticket)).getFirst());
        List<AdminSupportTicketDTO> others = dtos.stream().filter(d -> !d.id().equals(ticket.getId())).toList();
        return AdminSupportTicketDTO.Detail.of(self, ticket, others);
    }

    /** Builds the inbox rows with two grouped queries (message counts, tickets per user) instead of one per row. */
    private List<AdminSupportTicketDTO> toAdminDtos(List<SupportTicket> tickets) {
        if (tickets.isEmpty()) return List.of();
        Map<Long, Long> messageCounts = toMap(messageRepository.countByTicketIds(
                tickets.stream().map(SupportTicket::getId).toList()));
        Map<UUID, Long> ticketsPerUser = toMap(ticketRepository.countByAuthorIds(
                tickets.stream().map(t -> t.getAuthor().getId()).collect(Collectors.toSet())));
        return tickets.stream()
                .map(t -> AdminSupportTicketDTO.from(t,
                        messageCounts.getOrDefault(t.getId(), 0L),
                        ticketsPerUser.getOrDefault(t.getAuthor().getId(), 1L)))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static <K> Map<K, Long> toMap(List<Object[]> rows) {
        Map<K, Long> map = new HashMap<>();
        for (Object[] row : rows) map.put((K) row[0], (Long) row[1]);
        return map;
    }

    private static String normalizeSearch(String search) {
        if (search == null || search.isBlank()) return null;
        String trimmed = search.trim();
        if (trimmed.length() > InputLimits.SEARCH_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search text too long");
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    private static boolean matches(SupportTicket t, String query) {
        VenusUser u = t.getAuthor();
        String ticketNumber = query.startsWith("#") ? query.substring(1) : query;
        return contains(u.getUsername(), query)
                || (u.getEmail() != null && contains(u.getEmail().getValue(), query))
                || u.getId().toString().contains(query)
                || t.getId().toString().equals(ticketNumber)
                || contains(t.getSubject(), query);
    }

    private static boolean contains(String value, String query) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(query);
    }

    private void audit(Admin admin, String action, SupportTicket ticket, String details) {
        String subject = ticket.getSubject();
        String excerpt = subject.length() > 200 ? subject.substring(0, 200) + "…" : subject;
        adminAuditService.log(admin, action, ticket.getAuthor(), details.length() > 1000 ? details.substring(0, 1000) : details,
                Map.of("ticketId", ticket.getId(), "subject", excerpt));
    }

    private void notifyBothSides(SupportTicket ticket) {
        sseStreamService.broadcastAdminEvent(ADMIN_EVENT, ticket.getId());
        sseStreamService.emitEvent(ticket.getAuthor().getId(), USER_EVENT, ticket.getId());
    }
}
