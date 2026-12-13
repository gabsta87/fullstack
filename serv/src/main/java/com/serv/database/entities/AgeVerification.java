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

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * An advertiser's age verification: the identity document (front and back) and a selfie holding it, reviewed by an
 * admin. The images are private and kept (every sending also has its {@link IdentityDocument} row); this row holds
 * the latest sending and its decision. One row per advertiser, reused by a new request after a refusal.
 */
@Entity
@Getter
@Setter
@NoArgsConstructor
@Table(name = TableNames.AGE_VERIFICATIONS, indexes = {
        @Index(name = "idx_age_verification_status", columnList = "status")
})
public class AgeVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "worker_id", nullable = false, unique = true)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Worker worker;

    /** PENDING_APPROVAL, CERTIFIED, REJECTED, or NOT_CERTIFIED (revoked). */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 24)
    private CertificationStatus status;

    /** Private URLs of the latest sending: the document's front and back, and the selfie holding it. */
    @Column(name = "document_url")
    private String documentUrl;

    @Column(name = "document_back_url")
    private String documentBackUrl;

    @Column(name = "selfie_url")
    private String selfieUrl;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    /** The admin who decided (kept as an id: the admin account may be deleted later). */
    @Column(name = "processed_by_admin_id")
    private java.util.UUID processedByAdminId;

    /** Birthdate read on the document by the admin (approved requests only). */
    @Column(name = "document_birthdate")
    private LocalDate documentBirthdate;

    /** Reason given to the advertiser when refused or revoked. */
    @Column(name = "comment", length = 1000)
    private String comment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "locked_by_admin_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Admin lockedByAdmin;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    public AgeVerification(Worker worker) {
        this.worker = worker;
    }

    public boolean isUnderReview() {
        return lockedByAdmin != null;
    }

    /** New images: back to the admins' queue. */
    public void submit(String documentUrl, String documentBackUrl, String selfieUrl) {
        this.documentUrl = documentUrl;
        this.documentBackUrl = documentBackUrl;
        this.selfieUrl = selfieUrl;
        this.status = CertificationStatus.PENDING_APPROVAL;
        this.createdAt = LocalDateTime.now();
        this.processedAt = null;
        this.processedByAdminId = null;
        this.documentBirthdate = null;
        this.comment = null;
        release();
    }

    public void release() {
        this.lockedByAdmin = null;
        this.lockedAt = null;
    }
}
