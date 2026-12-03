package com.serv.database.entities;

import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;

/** One message of an {@link AdminConversation}. */
@Data
@Entity
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@Table(name = TableNames.ADMIN_CONVERSATION_MESSAGES, indexes = {
        @Index(name = "idx_admin_conv_message_conversation", columnList = "conversation_id"),
        @Index(name = "idx_admin_conv_message_author", columnList = "author_id")
})
public class AdminConversationMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    @ToString.Exclude
    private AdminConversation conversation;

    /** Null once the author's account is deleted. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    @ToString.Exclude
    private Admin author;

    /** Who wrote it, kept when the author's account is deleted. */
    @Column(name = "author_name")
    private String authorName;

    @Column(nullable = false, length = InputLimits.SUPPORT_MESSAGE_MAX)
    private String content;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    AdminConversationMessage(AdminConversation conversation, Admin author, String content) {
        this.conversation = conversation;
        this.author = author;
        this.authorName = AdminConversation.nameOf(author);
        this.content = content;
        this.createdAt = SupportTicket.now();
    }
}
