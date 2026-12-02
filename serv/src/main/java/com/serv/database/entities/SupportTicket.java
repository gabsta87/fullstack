package com.serv.database.entities;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import com.serv.common.TicketStatus;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * A conversation between a user (visitor or advertiser) and the admins.
 * The admin inbox lists tickets by {@link #lastMessageAt}, oldest first.
 */
@Data
@Entity
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@Table(name = TableNames.SUPPORT_TICKETS, indexes = {
        @Index(name = "idx_support_ticket_author", columnList = "author_id"),
        @Index(name = "idx_support_ticket_status_last", columnList = "status, last_message_at")
})
public class SupportTicket {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    @ToString.Exclude
    private VenusUser author;

    @Column(nullable = false, length = InputLimits.SUPPORT_SUBJECT_MAX)
    private String subject;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(nullable = false, length = 16)
    private TicketStatus status = TicketStatus.OPEN;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    /** True when an admin replied and the user has not opened the ticket since. */
    @Column(name = "unread_by_user", nullable = false)
    private boolean unreadByUser = false;

    /** Last admin who replied to or closed the ticket (null if none, or if that admin was deleted). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handled_by_id")
    @ToString.Exclude
    private Admin handledBy;

    @Column(name = "handled_at")
    private Instant handledAt;

    @OneToMany(mappedBy = "ticket", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC, id ASC")
    @ToString.Exclude
    private List<SupportMessage> messages = new ArrayList<>();

    public SupportTicket(VenusUser author, String subject) {
        this.author = author;
        this.subject = subject;
        this.createdAt = now();
        this.lastMessageAt = this.createdAt;
    }

    /** Message written by the ticket's author: the ticket waits for an admin again. */
    public SupportMessage addUserMessage(String content) {
        SupportMessage message = new SupportMessage(this, author, false, content);
        messages.add(message);
        lastMessageAt = message.getCreatedAt();
        status = TicketStatus.OPEN;
        return message;
    }

    /** Reply from an admin: the ticket is handled and shown as unread to the user. */
    public SupportMessage addAdminReply(Admin admin, String content) {
        SupportMessage message = new SupportMessage(this, admin, true, content);
        messages.add(message);
        lastMessageAt = message.getCreatedAt();
        status = TicketStatus.ANSWERED;
        unreadByUser = true;
        markHandledBy(admin);
        return message;
    }

    public void close(Admin admin) {
        status = TicketStatus.CLOSED;
        markHandledBy(admin);
    }

    public void reopen() {
        status = TicketStatus.OPEN;
    }

    private void markHandledBy(Admin admin) {
        handledBy = admin;
        handledAt = now();
    }

    /** Database precision is microseconds; truncating keeps saved and in-memory values equal (Linux clocks give nanoseconds). */
    static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
