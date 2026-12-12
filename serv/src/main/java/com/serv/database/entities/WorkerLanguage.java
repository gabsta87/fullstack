package com.serv.database.entities;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.serv.common.Language;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * A language an advertiser speaks, with the level.
 */
@Data
@Embeddable
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
public class WorkerLanguage {

    @EqualsAndHashCode.Include
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "language", nullable = false)
    private Language language;

    // Mastery level (1 to 4): Beginner - Intermediate - Good - Native
    @Column(name = "mastery_level", nullable = false)
    private int masteryLevel;

    public String toString() {
        return language.toString() + " - " + masteryLevel;
    }
}