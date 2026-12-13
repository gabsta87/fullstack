package com.serv.database.entities;

import com.serv.common.CertificationStatus;
import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * One sending of identity documents by an advertiser, for the age certification: the document's front and back and
 * a selfie holding it. Every sending is kept, refused ones included (legal obligation): the files are never deleted
 * while the account exists, nor for {@link Worker#IDENTITY_RETENTION} after it is closed. Admins only.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = TableNames.IDENTITY_DOCUMENTS, indexes = {
        @Index(name = "idx_identity_document_worker", columnList = "worker_id")
})
public class IdentityDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "worker_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Worker worker;

    /** Private URLs (served to admins only, see MediaStorageService.AGE_DOCUMENT_URL_PREFIX). */
    @Column(name = "front_url", nullable = false)
    private String frontUrl;

    @Column(name = "back_url", nullable = false)
    private String backUrl;

    @Column(name = "selfie_url", nullable = false)
    private String selfieUrl;

    @Column(name = "submitted_at", nullable = false)
    private LocalDateTime submittedAt;

    /** PENDING_APPROVAL until an admin decides, then CERTIFIED or REJECTED. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 24)
    private CertificationStatus status = CertificationStatus.PENDING_APPROVAL;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    /** Test data only (dev and staging profiles): generated specimen images, never real documents. */
    @Column(name = "specimen", nullable = false, columnDefinition = "boolean default false")
    private boolean specimen;

    public IdentityDocument(Worker worker, String frontUrl, String backUrl, String selfieUrl, LocalDateTime submittedAt) {
        this.worker = worker;
        this.frontUrl = frontUrl;
        this.backUrl = backUrl;
        this.selfieUrl = selfieUrl;
        this.submittedAt = submittedAt;
    }
}
