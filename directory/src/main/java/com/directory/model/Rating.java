package com.directory.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;

/**
 * One author's rating of a phone number (one per author and number, which the author can change).
 * {@link #authorRef} is a pseudonym computed by Venus: this service never knows who the author is.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@Table(name = "ratings",
        uniqueConstraints = @UniqueConstraint(name = "uk_rating_entry_author", columnNames = {"entry_id", "author_ref"}),
        indexes = {
                @Index(name = "idx_rating_author", columnList = "author_ref"),
                @Index(name = "idx_rating_updated", columnList = "updated_at")
        })
public class Rating {

    public static final int COMMENT_MAX = 1000;
    public static final int HIDDEN_REASON_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entry_id", nullable = false)
    private PhoneEntry entry;

    @Column(name = "author_ref", nullable = false, length = 64, updatable = false)
    private String authorRef;

    /** 1 (very bad) to 5 (very good). */
    @Column(nullable = false)
    private int score;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "rating_categories", joinColumns = @JoinColumn(name = "rating_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private Set<Category> categories = EnumSet.noneOf(Category.class);

    @Column(length = COMMENT_MAX)
    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Hidden by an admin: no longer shown nor counted anywhere (kept for the moderation history). */
    @Column(nullable = false)
    private boolean hidden = false;

    @Column(name = "hidden_reason", length = HIDDEN_REASON_MAX)
    private String hiddenReason;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    public Rating(PhoneEntry entry, String authorRef) {
        this.entry = entry;
        this.authorRef = authorRef;
        this.createdAt = now();
        this.updatedAt = this.createdAt;
    }

    /** New content from the author: it becomes visible again only if it was not hidden by an admin. */
    public void update(int score, Set<Category> categories, String comment) {
        this.score = score;
        this.categories = categories.isEmpty() ? EnumSet.noneOf(Category.class) : EnumSet.copyOf(categories);
        this.comment = comment;
        this.updatedAt = now();
    }

    public void hide(String reason) {
        hidden = true;
        hiddenReason = reason;
        hiddenAt = now();
    }

    public void unhide() {
        hidden = false;
        hiddenReason = null;
        hiddenAt = null;
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
