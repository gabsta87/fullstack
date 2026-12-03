package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Address of the phone directory service and its keys, set by a super admin (a single row). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = TableNames.DIRECTORY_CONFIG)
public class DirectoryConfig {

    public static final int SINGLE_ROW_ID = 1;

    @Id
    private Integer id = SINGLE_ROW_ID;

    @Column(length = 255)
    private String url;

    /**
     * Server key chosen by Venus when it paired with the directory (sent in X-Directory-Key). Unused when
     * DIRECTORY_API_KEY is set. Never exposed by the API, never logged.
     */
    @Column(length = 128)
    private String apiKey;

    /** When the pairing (or the last key renewal) succeeded. */
    private LocalDateTime pairedAt;

    /** Key of the authors' pseudonyms, generated once when DIRECTORY_AUTHOR_KEY is not set. Never changed. */
    @Column(length = 128)
    private String authorKey;

        private LocalDateTime updatedAt;

    /** Super admin who made the last change (plain id: the audit log keeps the history). */
    private UUID updatedBy;
}
