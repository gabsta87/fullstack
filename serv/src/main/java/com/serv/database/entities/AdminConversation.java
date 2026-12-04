package com.serv.database.entities;

import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A private conversation between two admins: only they see it (never the shared support inbox).
 * A participant whose account is deleted becomes null: the other one keeps the history but cannot write any more.
 */
@Data
@Entity
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@Table(name = TableNames.ADMIN_CONVERSATIONS, indexes = {
        @Index(name = "idx_admin_conversation_starter", columnList = "starter_id"),
        @Index(name = "idx_admin_conversation_recipient", columnList = "recipient_id")
})
public class AdminConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /** The admin who wrote first. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "starter_id")
    @ToString.Exclude
    private Admin starter;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recipient_id")
    @ToString.Exclude
    private Admin recipient;

    /** Names the participants had, shown once their account is deleted (until then, read from the account). */
    @Column(name = "starter_name")
    private String starterName;

    @Column(name = "recipient_name")
    private String recipientName;

    @Column(nullable = false, length = InputLimits.SUPPORT_SUBJECT_MAX)
    private String subject;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "last_message_at", nullable = false)
    private Instant lastMessageAt;

    @Column(name = "unread_by_starter", nullable = false)
    private boolean unreadByStarter = false;

    @Column(name = "unread_by_recipient", nullable = false)
    private boolean unreadByRecipient = true;

    @OneToMany(mappedBy = "conversation", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC, id ASC")
    @ToString.Exclude
    private List<AdminConversationMessage> messages = new ArrayList<>();

    public AdminConversation(Admin starter, Admin recipient, String subject) {
        this.starter = starter;
        this.recipient = recipient;
        this.starterName = nameOf(starter);
        this.recipientName = nameOf(recipient);
        this.subject = subject;
        this.createdAt = SupportTicket.now();
        this.lastMessageAt = this.createdAt;
    }

    public boolean isStarter(UUID adminId) {
        return starter != null && starter.getId().equals(adminId);
    }

    public boolean isParticipant(UUID adminId) {
        return isStarter(adminId) || (recipient != null && recipient.getId().equals(adminId));
    }

    /** The other participant, seen from {@code adminId} (null once deleted). */
    public Admin otherThan(UUID adminId) {
        return isStarter(adminId) ? recipient : starter;
    }

    /** The other participant's current name, or the one they had once deleted. */
    public String otherNameThan(UUID adminId) {
        Admin other = otherThan(adminId);
        if (other != null) return nameOf(other);
        return isStarter(adminId) ? recipientName : starterName;
    }

    public boolean isUnreadBy(UUID adminId) {
        return isStarter(adminId) ? unreadByStarter : unreadByRecipient;
    }

    public void markReadBy(UUID adminId) {
        if (isStarter(adminId)) unreadByStarter = false;
        else unreadByRecipient = false;
    }

    /** A message from one participant: unread for the other one. */
    public AdminConversationMessage add(Admin author, String content) {
        AdminConversationMessage message = new AdminConversationMessage(this, author, content);
        messages.add(message);
        lastMessageAt = message.getCreatedAt();
        if (isStarter(author.getId())) unreadByRecipient = true;
        else unreadByStarter = true;
        return message;
    }

    /** Pseudonym, else address for an admin who has not chosen one yet (only admins see it). */
    public static String nameOf(Admin admin) {
        return admin.hasPseudonym() ? admin.getUsername() : admin.getEmail().getValue();
    }
}
