package com.serv.database.entities;

import com.serv.common.DirectoryCategory;
import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;

/**
 * An advertiser's rating of a phone number: one per author and number, which the author can change or withdraw.
 * The author is null once their account is deleted (the rating stays, with nobody behind it).
 */
@Getter
@Entity
@NoArgsConstructor
@Table(name = TableNames.DIRECTORY_RATINGS,
        uniqueConstraints = @UniqueConstraint(name = "uk_directory_rating_entry_author", columnNames = {"entry_id", "author_id"}),
        indexes = @Index(name = "idx_directory_rating_updated", columnList = "updated_at"))
public class DirectoryRating {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "entry_id", nullable = false)
    private DirectoryPhoneEntry entry;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private Worker author;

    /** 1 (very bad) to 5 (very good). */
    @Column(nullable = false)
    private int score;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = TableNames.DIRECTORY_RATING_CATEGORIES, joinColumns = @JoinColumn(name = "rating_id"))
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "category", nullable = false, length = 32)
    private Set<DirectoryCategory> categories = EnumSet.noneOf(DirectoryCategory.class);

    @Column(length = InputLimits.DIRECTORY_COMMENT_MAX)
    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Hidden by an admin: no longer shown nor counted anywhere (kept for the moderation history). */
    @Column(nullable = false)
    private boolean hidden = false;

    @Column(name = "hidden_reason", length = InputLimits.DIRECTORY_HIDE_REASON_MAX)
    private String hiddenReason;

    @Column(name = "hidden_at")
    private Instant hiddenAt;

    public DirectoryRating(DirectoryPhoneEntry entry, Worker author) {
        this.entry = entry;
        this.author = author;
        this.createdAt = now();
        this.updatedAt = this.createdAt;
    }

    /** New content from the author; a rating hidden by an admin stays hidden. */
    public void update(int score, Set<DirectoryCategory> categories, String comment) {
        this.score = score;
        this.categories = categories.isEmpty() ? EnumSet.noneOf(DirectoryCategory.class) : EnumSet.copyOf(categories);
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
