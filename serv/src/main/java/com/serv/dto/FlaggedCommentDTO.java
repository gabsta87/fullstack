package com.serv.dto;

import com.serv.database.entities.Comment;
import com.serv.database.entities.Worker;

/**
 * A comment flagged by the advertiser, waiting for an admin (moderation tab).
 * workerCommentsFlagged / workerFlagsRejected: how many comments this advertiser flagged so far, and how many an
 * admin restored, a hint of an advertiser hiding criticism.
 */
public record FlaggedCommentDTO(
        Long id,
        String content,
        String date,
        String flaggedAt,
        String flagReason,
        String authorId,
        String authorUsername,
        String authorEmail,
        String workerId,
        String workerUsername,
        int workerCommentsFlagged,
        int workerFlagsRejected
) {
    public static FlaggedCommentDTO from(Comment c) {
        Worker w = c.getWorker();
        return new FlaggedCommentDTO(
                c.getId(),
                c.getContent(),
                c.getDate() != null ? c.getDate().toString() : null,
                c.getFlaggedAt() != null ? c.getFlaggedAt().toString() : null,
                c.getFlagReason(),
                c.getAuthor().getId().toString(),
                c.getAuthor().getUsername(),
                c.getAuthor().getEmail().getValue(),
                w.getId().toString(),
                w.getUsername(),
                w.getCommentsFlagged(),
                w.getCommentFlagsRejected()
        );
    }
}
