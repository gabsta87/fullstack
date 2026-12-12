package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Date;

/**
 * A visitor's comment on an advertiser (one per visitor and advertiser), with its moderation state: flagged by the
 * advertiser, refused or restored by an admin.
 */
@Data
@Entity
@NoArgsConstructor
@Table(name = TableNames.COMMENTS)
public class Comment {
    @Id
    @Basic(optional = false)
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;
    @Basic(optional = false)
    @Column(nullable = false)
    private String content;
    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private Client author;
    @Basic(optional = false)
    @Column(nullable = false)
    private Instant date;
    @ManyToOne
    @JoinColumn(name = "worker_id")
    private Worker worker;

    /** Flagged by the advertiser: hidden from the public profile until an admin deletes or restores it. */
    @Column(name = "flagged_at")
    private Instant flaggedAt;

    @Column(name = "flag_reason", length = com.serv.common.InputLimits.REASON_MAX)
    private String flagReason;

    /**
     * Flag upheld by an admin: the comment stays hidden (it keeps its flag) and leaves the admins' queue. Its author
     * can no longer edit nor delete it, so they cannot write another comment on this profile either.
     */
    @Column(nullable = false)
    private boolean rejected = false;

    /** Restored by an admin: cannot be flagged again until its author edits it. */
    @Column(name = "moderation_cleared", nullable = false)
    private boolean moderationCleared = false;

    public boolean isFlagged() {
        return flaggedAt != null;
    }

    public Comment(Client author, Worker target, String content) {
        this.author = author;
        this.worker = target;
        this.content = content;
        this.date = Instant.now();
    }

    public void refreshDate() {
        this.date = Instant.now();
    }

    /** New content from the author: an admin's earlier decision no longer covers it. */
    public void edit(String content) {
        this.content = content;
        this.moderationCleared = false;
        refreshDate();
    }
}
