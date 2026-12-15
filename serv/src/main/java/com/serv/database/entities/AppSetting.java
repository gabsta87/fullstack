package com.serv.database.entities;

import com.serv.common.SettingKey;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

/** One admin setting. A missing row means the default value of its {@link SettingKey}. */
@Data
@NoArgsConstructor
@Entity
@Table(name = TableNames.APP_SETTINGS)
public class AppSetting {

    /**
     * VARCHAR, not a native MySQL ENUM: Hibernate never adds new values to an ENUM column, so a new key
     * could not be saved (HTTP 500). With this type, `ddl-auto: update` converts an existing ENUM column at startup.
     * Nor does it update a CHECK constraint: see NoCheckDialectResolver.
     */
    @Id
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(length = 64)
    private SettingKey name;

    @Column(name = "setting_value", nullable = false)
    private int value;

    private LocalDateTime updatedAt;

    /** Admin who made the last change (plain id: the audit log keeps the history). */
    private UUID updatedBy;

    public AppSetting(SettingKey name) {
        this.name = name;
    }
}
