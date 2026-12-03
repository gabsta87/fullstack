package com.directory.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * The paired Venus backend (a single row). Only the SHA-256 of its key is stored: a copy of the database
 * does not give the key. Deleting this row (then restarting) makes the directory print a new pairing code.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@Table(name = "partner")
public class Partner {

    public static final int SINGLE_ROW_ID = 1;

    @Id
    private Integer id = SINGLE_ROW_ID;

    /** Lowercase hex SHA-256 of the key sent by Venus in X-Directory-Key. */
    @Column(name = "key_hash", nullable = false, length = 64)
    private String keyHash;

    @Column(name = "paired_at", nullable = false)
    private Instant pairedAt;

    @Column(name = "key_changed_at", nullable = false)
    private Instant keyChangedAt;
}
