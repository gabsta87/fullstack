package com.serv.database.entities;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.serv.common.TableNames;
import com.serv.common.CertificationStatus;
import com.serv.database.listeners.CertificationRequestEventListener;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

/**
 * An advertiser's photo certification request: the photo holding the verification code, its status, and the
 * lock of the admin reviewing it.
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@EntityListeners({AuditingEntityListener.class, CertificationRequestEventListener.class})
@Entity
@Table(name = TableNames.CERTIFICATION_REQUESTS, indexes = {
        @Index(name = "idx_certification_status", columnList = "status")
})
public class CertificationRequest {

    @Id
    @EqualsAndHashCode.Include
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ToString.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "locked_by_admin_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Admin lockedByAdmin = null;

    private boolean underReview = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "worker_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Worker worker;

    @Column(name = "verification_code", nullable = false, length = 10)
    private String verificationCode;

    @ToString.Exclude
    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "photo_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Photo certificationPhoto;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "status", nullable = false, length = 24)
    private CertificationStatus status;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    private String comment;

    public CertificationRequest(Worker worker) {
        this.worker = worker;
        this.verificationCode = worker.getVerificationCode();
        this.createdAt = LocalDateTime.now();
        this.processedAt = LocalDateTime.now();
        this.status = CertificationStatus.PENDING_APPROVAL;
    }
}