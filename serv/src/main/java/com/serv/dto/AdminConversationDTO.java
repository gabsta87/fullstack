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
 * @param otherName    their name, kept after the deletion
 * @param messages     null in the list, filled when one conversation is opened
 */
public record AdminConversationDTO(Long id, String subject, UUID otherId, String otherName, boolean otherDeleted,
                                   boolean unread, Instant createdAt, Instant lastMessageAt, List<Message> messages) {

    /** mine: written by the admin reading it. */
    public record Message(Long id, boolean mine, String authorName, String content, Instant createdAt) {
        static Message from(AdminConversationMessage m, UUID viewerId) {
            boolean mine = m.getAuthor() != null && m.getAuthor().getId().equals(viewerId);
            return new Message(m.getId(), mine, m.getAuthorName(), m.getContent(), m.getCreatedAt());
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
                c.otherNameThan(viewerId), other == null, c.isUnreadBy(viewerId), c.getCreatedAt(),
                c.getLastMessageAt(), messages);
    }
}
