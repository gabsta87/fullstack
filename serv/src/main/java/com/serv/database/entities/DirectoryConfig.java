package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

/** Address of the phone directory service, set by a super admin (a single row). */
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

    private LocalDateTime updatedAt;

    /** Super admin who made the last change (plain id: the audit log keeps the history). */
    private UUID updatedBy;
}
