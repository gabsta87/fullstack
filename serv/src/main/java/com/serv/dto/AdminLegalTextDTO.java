package com.serv.dto;

import com.serv.database.entities.AdminConversation;
import com.serv.database.entities.LegalText;

import java.time.LocalDateTime;

/**
 * A version of a legal text, as the admins see it (legal texts tab): who published it and when, and whether it was
 * a correction that kept the acceptances.
 *
 * @param authorName the admin's pseudonym; null for the texts shipped with the site or an admin since deleted
 *                   (the logs keep who published it)
 */
public record AdminLegalTextDTO(String key, String language, int version, LocalDateTime publishedAt,
                                String authorName, boolean minorChange, String content) {

    public static AdminLegalTextDTO from(LegalText text) {
        return new AdminLegalTextDTO(text.getName(), text.getLanguage(), text.getVersion(), text.getLastUpdate(),
                text.getAuthor() != null ? AdminConversation.nameOf(text.getAuthor()) : null,
                text.isMinorChange(), text.getContent());
    }
}
