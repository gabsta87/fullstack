package com.serv.dto;

import com.serv.database.entities.Admin;
import com.serv.database.entities.AdminConversation;
import com.serv.database.entities.AdminConversationMessage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A private conversation between two admins, seen by one of them.
 *
 * @param otherId      the other admin (null once their account is deleted: no more replies)
 * @param otherName    their pseudonym (their address while they have none), kept after the deletion
 * @param otherEmail   their address, shown smaller (null once deleted)
 * @param messages     null in the list, filled when one conversation is opened
 */
public record AdminConversationDTO(Long id, String subject, UUID otherId, String otherName, String otherEmail,
                                   boolean otherDeleted,
                                   boolean unread, Instant createdAt, Instant lastMessageAt, List<Message> messages) {

    /** mine: written by the admin reading it; authorName: the author's current name, or the one they had once deleted. */
    public record Message(Long id, boolean mine, String authorName, String content, Instant createdAt) {
        static Message from(AdminConversationMessage m, UUID viewerId) {
            boolean mine = m.getAuthor() != null && m.getAuthor().getId().equals(viewerId);
            String name = m.getAuthor() != null ? AdminConversation.nameOf(m.getAuthor()) : m.getAuthorName();
            return new Message(m.getId(), mine, name, m.getContent(), m.getCreatedAt());
        }
    }

    public static AdminConversationDTO summary(AdminConversation c, UUID viewerId) {
        return of(c, viewerId, null);
    }

    public static AdminConversationDTO detail(AdminConversation c, UUID viewerId) {
        return of(c, viewerId, c.getMessages().stream().map(m -> Message.from(m, viewerId)).toList());
    }

    private static AdminConversationDTO of(AdminConversation c, UUID viewerId, List<Message> messages) {
        Admin other = c.otherThan(viewerId);
        return new AdminConversationDTO(c.getId(), c.getSubject(), other != null ? other.getId() : null,
                c.otherNameThan(viewerId), other != null ? other.getEmail().getValue() : null, other == null, c.isUnreadBy(viewerId), c.getCreatedAt(),
                c.getLastMessageAt(), messages);
    }
}
