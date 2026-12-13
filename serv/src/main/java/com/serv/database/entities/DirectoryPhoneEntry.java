package com.serv.database.entities;

import com.serv.common.InputLimits;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * A phone number of the directory, in its stored form (E.164, or digits only when the country is unknown: see PhoneNumbers). Forgotten once its last rating is gone.
 * Never logged: logs name the entry by its id.
 */
@Getter
@Entity
@NoArgsConstructor
@Table(name = TableNames.DIRECTORY_PHONE_ENTRIES)
public class DirectoryPhoneEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = InputLimits.DIRECTORY_PHONE_STORED_MAX, updatable = false)
    private String phone;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public DirectoryPhoneEntry(String phone) {
        this.phone = phone;
        this.createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
    }
}
