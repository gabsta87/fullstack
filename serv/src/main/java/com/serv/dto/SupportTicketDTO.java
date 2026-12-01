package com.serv.dto;

import com.serv.common.TicketStatus;
import com.serv.database.entities.SupportMessage;
import com.serv.database.entities.SupportTicket;

import java.time.Instant;
import java.util.List;

/**
 * A support ticket as its author sees it. Replies are signed "support":
 * users never see which admin answered (admins do, see {@link AdminSupportTicketDTO}).
 */
public record SupportTicketDTO(
        Long id,
        String subject,
        TicketStatus status,
        Instant createdAt,
        Instant lastMessageAt,
        boolean unread,
        /** Null in the list of tickets, filled when one ticket is opened. */
        List<Message> messages
) {

    public record Message(Long id, boolean fromSupport, String content, Instant createdAt) {
        static Message from(SupportMessage m) {
            return new Message(m.getId(), m.isFromAdmin(), m.getContent(), m.getCreatedAt());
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
