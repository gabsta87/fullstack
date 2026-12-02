package com.directory.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * A phone number known to the directory. The number itself is never stored: only {@link #phoneKey},
 * an HMAC (secret key of this service) of the hash computed by Venus. Without that key, a copy of the
 * database cannot be matched against phone numbers.
 */
@Getter
@Entity
@NoArgsConstructor
@Table(name = "phone_entries")
public class PhoneEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "phone_key", nullable = false, unique = true, length = 64, updatable = false)
    private String phoneKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public PhoneEntry(String phoneKey) {
        this.phoneKey = phoneKey;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
