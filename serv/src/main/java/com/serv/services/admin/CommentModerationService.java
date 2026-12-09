package com.serv.services.admin;

import com.serv.common.InputLimits;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Comment;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.CommentRepository;
import com.serv.database.repositories.WorkerRepository;
import com.serv.dto.CommentDTO;
import com.serv.dto.FlaggedCommentDTO;
import com.serv.services.AdminAuditService;
import com.serv.services.SseStreamService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

import static com.serv.services.AdminAuditService.excerpt;

/**
 * Moderation of the visitors' comments (reports tab, comments view). A comment flagged by its advertiser is hidden
 * until an admin decides: restored (public again) or refused (hidden for good, kept so that its author cannot write
 * another one on that profile). Admins may also edit or delete any comment. The audit log keeps an excerpt.
 */
@Service
@RequiredArgsConstructor
public class CommentModerationService {

    private final CommentRepository commentRepository;
    private final WorkerRepository workerRepository;
    private final SseStreamService sse;
    private final AdminAuditService audit;

    /** Flagged comments waiting for a decision, oldest flag first. */
    @Transactional(readOnly = true)
    public List<FlaggedCommentDTO> flagged() {
        return commentRepository.findFlagged().stream().map(FlaggedCommentDTO::from).toList();
    }

    /** Deletes a comment; the advertiser's remaining comments back. */
    @Transactional
    public List<CommentDTO> delete(Long id, Admin admin) {
        Comment c = find(id);
        Worker worker = c.getWorker();
        if (c.getAuthor() != null) c.getAuthor().removeComment(c);
        List<CommentDTO> remaining = List.of();
        if (worker != null) {
            worker.getComments().remove(c);
            remaining = worker.getComments().stream().map(CommentDTO::from).toList();
        }
        commentRepository.delete(c);
        if (c.isFlagged()) sse.broadcastAdminEvent("COMMENT_UPDATED", id);

        audit.log(admin, "COMMENT_DELETED", Map.of("commentId", id, "workerId", worker != null ? worker.getId().toString() : "",
                        "content", excerpt(c.getContent())),
                "Comment deleted on worker #" + (worker != null ? worker.getId() : "unknown"), null);
        return remaining;
    }

    /** Replaces the text of a comment (the previous text kept in the audit log). */
    @Transactional
    public CommentDTO edit(Long id, String content, Admin admin) {
        if (content == null || content.isBlank() || content.length() > InputLimits.COMMENT_MAX) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid comment content.");
        }
        Comment comment = find(id);
        String before = comment.getContent();
        comment.setContent(content.trim());
        audit.log(admin, "COMMENT_EDITED", Map.of("commentId", comment.getId(), "workerId", comment.getWorker().getId().toString(),
                "before", excerpt(before)), "Comment edited on worker #" + comment.getWorker().getId(), null);
        return CommentDTO.from(comment);
    }

    /**
     * The flag was not justified: the comment is public again and cannot be flagged again until its author edits it.
     * Counted on the advertiser (flags restored by an admin).
     */
    @Transactional
    public CommentDTO restore(Long id, Admin admin) {
        Comment c = find(id);
        if (!c.isFlagged()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This comment is not flagged.");
        }
        String reason = c.getFlagReason();
        c.setFlaggedAt(null);
        c.setFlagReason(null);
        c.setRejected(false);
        c.setModerationCleared(true);
        Worker worker = c.getWorker();
        worker.setCommentFlagsRejected(worker.getCommentFlagsRejected() + 1);
        commentRepository.save(c);
        workerRepository.save(worker);

        audit.log(admin, "COMMENT_RESTORED", worker, "Flagged comment restored on worker #" + worker.getId(),
                Map.of("commentId", id, "content", excerpt(c.getContent()), "flagReason", reason == null ? "" : excerpt(reason)));
        sse.broadcastAdminEvent("COMMENT_UPDATED", id);
        return CommentDTO.from(c);
    }

    /**
     * The flag was justified: the comment stays hidden for good. Kept (not deleted) so that its author can neither
     * delete it nor write another one on this profile; they can no longer edit it either.
     */
    @Transactional
    public CommentDTO reject(Long id, Admin admin) {
        Comment c = find(id);
        if (!c.isFlagged() || c.isRejected()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This comment is not waiting for a decision.");
        }
        c.setRejected(true);
        commentRepository.save(c);
        Worker worker = c.getWorker();
        audit.log(admin, "COMMENT_REJECTED", worker, "Flagged comment refused on worker #" + worker.getId(),
                Map.of("commentId", id, "content", excerpt(c.getContent()),
                        "flagReason", c.getFlagReason() == null ? "" : excerpt(c.getFlagReason())));
        sse.broadcastAdminEvent("COMMENT_UPDATED", id);
        return CommentDTO.from(c);
    }

    private Comment find(Long id) {
        return commentRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Comment not found"));
    }
}
