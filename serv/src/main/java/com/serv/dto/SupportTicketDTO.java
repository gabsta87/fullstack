package com.serv.dto;

import com.serv.common.TicketStatus;
import com.serv.database.entities.Admin;
import com.serv.database.entities.SupportMessage;
import com.serv.database.entities.VenusUser;
import org.hibernate.Hibernate;
import com.serv.database.entities.SupportTicket;

import java.time.Instant;
import java.util.List;

/**
 * A support ticket as its author sees it. Replies are signed "support" and the pseudonym of the admin who
 * wrote them (never their address: an admin needs a pseudonym to reach the admin area, see Admin#hasPseudonym).
 */
public record SupportTicketDTO(
        Long id,
        String subject,
        TicketStatus status,
        Instant createdAt,
        Instant lastMessageAt,
        boolean unread,
        // Null in the list of tickets, filled when one ticket is opened
        List<Message> messages
) {

    /** supportName: pseudonym of the admin who wrote a reply; null for the user's own messages, or once that admin is deleted. */
    public record Message(Long id, boolean fromSupport, String supportName, String content, Instant createdAt) {
        static Message from(SupportMessage m) {
            return new Message(m.getId(), m.isFromAdmin(), m.isFromAdmin() ? supportName(m.getAuthor()) : null,
                    m.getContent(), m.getCreatedAt());
        }

        private static String supportName(VenusUser author) {
            return Hibernate.unproxy(author) instanceof Admin admin && admin.hasPseudonym() ? admin.getUsername() : null;
        }
    }

    public static SupportTicketDTO summary(SupportTicket t) {
        return new SupportTicketDTO(t.getId(), t.getSubject(), t.getStatus(), t.getCreatedAt(),
                t.getLastMessageAt(), t.isUnreadByUser(), null);
    }

    public static SupportTicketDTO withMessages(SupportTicket t) {
        return new SupportTicketDTO(t.getId(), t.getSubject(), t.getStatus(), t.getCreatedAt(),
                t.getLastMessageAt(), t.isUnreadByUser(), t.getMessages().stream().map(Message::from).toList());
    }
}
