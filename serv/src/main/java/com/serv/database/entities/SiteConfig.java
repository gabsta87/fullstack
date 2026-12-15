package com.serv.database.entities;

import com.serv.common.ConfigKey;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;
import java.util.UUID;

/** One value of the site's configuration. Secrets are stored encrypted (see SecretCipher). */
@Data
@NoArgsConstructor
@Entity
@Table(name = TableNames.SITE_CONFIG)
public class SiteConfig {

    /**
     * Name of a {@link ConfigKey}. A plain text, not the enum itself: Hibernate would add a CHECK constraint listing
     * today's keys and never update it, so a key added later could not be saved.
     */
    @Id
    @Column(length = 64)
    private String name;

    @ToString.Exclude
    @Column(name = "config_value", nullable = false, length = 2000)
    private String value;

    private LocalDateTime updatedAt;

    /** Admin who made the last change (plain id: the audit log keeps the history). */
    private UUID updatedBy;

    public SiteConfig(ConfigKey key) {
        this.name = key.name();
    }
}
