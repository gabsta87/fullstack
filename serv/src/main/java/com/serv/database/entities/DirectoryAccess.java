package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * An advertiser's use of the phone directory: their pseudonym there, and what their access depends on.
 * Created on their first visit (start of the initial access). Access dates are computed from these
 * timestamps and the current admin settings, nothing is scheduled.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = TableNames.DIRECTORY_ACCESS)
public class DirectoryAccess {

    /** The worker's account id (plain id: the row is deleted with the account). */
    @Id
    private UUID workerId;

    /** Pseudonym sent to the directory instead of the account id. Lets the admins find the author back. */
    @Column(nullable = false, unique = true, length = 64)
    private String authorRef;

    @Column(nullable = false)
    private Instant firstUseAt;

    /** Last rating sent, new or changed (the wait between two ratings counts from it). */
    private Instant lastRatingAt;

    /** Last new rating (a number not rated before): it opens a few days of access. */
    private Instant lastPublicationAt;

    public DirectoryAccess(UUID workerId, String authorRef, Instant firstUseAt) {
        this.workerId = workerId;
        this.authorRef = authorRef;
        this.firstUseAt = firstUseAt;
    }
}
