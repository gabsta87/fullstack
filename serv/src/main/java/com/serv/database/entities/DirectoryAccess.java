package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * An advertiser's use of the phone directory: what their access depends on.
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

    @Column(nullable = false)
    private Instant firstUseAt;

    /** Last rating sent, new or changed (the wait between two ratings counts from it). */
    private Instant lastRatingAt;

    /** Last new rating (a number not rated before): it opens a few days of access. */
    private Instant lastPublicationAt;

    public DirectoryAccess(UUID workerId, Instant firstUseAt) {
        this.workerId = workerId;
        this.firstUseAt = firstUseAt;
    }
}
