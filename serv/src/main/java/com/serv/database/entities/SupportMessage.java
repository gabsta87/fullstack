package com.serv.database.entities;

import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;

/** One message of a {@link SupportTicket}, written by its author or by an admin. */
@Data
@Entity
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@Table(name = TableNames.SUPPORT_MESSAGES, indexes = {
        @Index(name = "idx_support_message_ticket", columnList = "ticket_id"),
        @Index(name = "idx_support_message_author", columnList = "author_id")
})
public class SupportMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ticket_id", nullable = false)
    @ToString.Exclude
    private SupportTicket ticket;

    /** Null once an admin who replied has been deleted ({@link #fromAdmin} still says who wrote it). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    @ToString.Exclude
    private VenusUser author;

    @Column(name = "from_admin", nullable = false)
    private boolean fromAdmin;

    @Column(nullable = false, length = InputLimits.SUPPORT_MESSAGE_MAX)
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    SupportMessage(SupportTicket ticket, VenusUser author, boolean fromAdmin, String content) {
        this.ticket = ticket;
        this.author = author;
        this.fromAdmin = fromAdmin;
        this.content = content;
        this.createdAt = SupportTicket.now();
    }
}
