package com.serv.dto;

import com.serv.common.TicketStatus;
import com.serv.common.UserRole;
import com.serv.database.entities.Admin;
import com.serv.database.entities.SupportMessage;
import com.serv.database.entities.SupportTicket;
import com.serv.database.entities.VenusUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A support ticket in the admin inbox: who wrote it, its state, and which admin handled it. */
public record AdminSupportTicketDTO(
        Long id,
        String subject,
        TicketStatus status,
        Instant createdAt,
        Instant lastMessageAt,
        long messageCount,
        UserRef user,
        AdminRef handledBy,
        Instant handledAt,
        /** All the tickets of this user, this one included. */
        long userTicketCount
) {

    public record UserRef(UUID id, String username, String email, UserRole role, boolean banned, boolean locked) {
        static UserRef from(VenusUser u) {
            return new UserRef(u.getId(), u.getUsername(),
                    u.getEmail() != null ? u.getEmail().getValue() : null,
                    u.getRole(), u.isBanned(), u.isLocked());
        }
    }

    /** {@code name} is the admin's username, or their email when they have none. */
    public record AdminRef(UUID id, String name) {
        static AdminRef from(VenusUser admin) {
            if (admin == null) return null;
            String name = admin.getUsername() != null && !admin.getUsername().isBlank()
                    ? admin.getUsername()
                    : admin.getEmail().getValue();
            return new AdminRef(admin.getId(), name);
        }
    }

    /** One message as admins see it: replies name their admin (null once that admin was deleted). */
    public record Message(Long id, boolean fromAdmin, AdminRef admin, String content, Instant createdAt) {
        static Message from(SupportMessage m) {
            return new Message(m.getId(), m.isFromAdmin(),
                    m.isFromAdmin() ? AdminRef.from(m.getAuthor()) : null,
                    m.getContent(), m.getCreatedAt());
        }
    }

    /** An opened ticket: its messages and the user's other tickets. */
    public record Detail(AdminSupportTicketDTO ticket, List<Message> messages, List<AdminSupportTicketDTO> otherTickets) {
        public static Detail of(AdminSupportTicketDTO ticket, SupportTicket entity, List<AdminSupportTicketDTO> others) {
            return new Detail(ticket, entity.getMessages().stream().map(Message::from).toList(), others);
        }
    }

    public static AdminSupportTicketDTO from(SupportTicket t, long messageCount, long userTicketCount) {
        Admin handler = t.getHandledBy();
        return new AdminSupportTicketDTO(t.getId(), t.getSubject(), t.getStatus(), t.getCreatedAt(),
                t.getLastMessageAt(), messageCount, UserRef.from(t.getAuthor()),
                AdminRef.from(handler), t.getHandledAt(), userTicketCount);
    }
}
