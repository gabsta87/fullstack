package com.serv.database.entities;

import com.serv.common.TableNames;
import jakarta.persistence.*;
import lombok.Data;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * One admin action in the audit log: who, what, on which target (a user, zone, service, comment or legal text),
 * and a JSON snapshot of the target so the entry stays readable after the target is deleted. Never deleted.
 */
@Entity
@Table(name = TableNames.ADMIN_AUDIT_LOGS)
@Data
public class AdminAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Null once the admin's account is deleted: formerAdminId / formerAdminName then say who it was. */
    @ManyToOne
    @JoinColumn(name = "admin_id")
    private Admin admin;

    /** Id of the admin who acted, kept when their account is deleted (the logs stay readable and filterable). */
    @Column(name = "former_admin_id", length = 36)
    private String formerAdminId;

    /** Name (or address) of the admin who acted, kept when their account is deleted. */
    @Column(name = "former_admin_name")
    private String formerAdminName;

    @Column(name = "action_type", nullable = false)
    private String actionType; // ex: "UPDATE_DAYS", "CERTIFY_PROFILE", "TOGGLE_STATUS"

    @ManyToOne
    @JoinColumn(name = "target_user_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private VenusUser userTarget;

    @ManyToOne
    @JoinColumn(name = "target_geographic_zone_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private GeographicZone regionTarget;

    @ManyToOne
    @JoinColumn(name = "target_service_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Service serviceTarget;

    @ManyToOne
    @JoinColumn(name = "target_comment_id")
    private Comment commentTarget;

    @ManyToOne
    @JoinColumn(name = "target_legal_text_id")
    private LegalText legalTextTarget;

    @Column(columnDefinition = "json", name = "target_snapshot")
    private String targetSnapshot;

    @Column(name = "details", length = 1000)
    private String details; // e.g. "Credit changed from 5 days to 30 days"

    @Column(name = "created_at")
    private LocalDateTime createdAt = LocalDateTime.now();

    public void setTarget(VenusUser userTarget){
        this.userTarget = userTarget;
    }

    public void setTarget(GeographicZone regionTarget){
        this.regionTarget = regionTarget;
    }

    public void setTarget(Service serviceTarget){
        this.serviceTarget = serviceTarget;
    }
    public void setTarget(Comment commentTarget){
        this.commentTarget = commentTarget;
    }

    public void setTarget(LegalText legalTextTarget){
        this.legalTextTarget = legalTextTarget;
    }

    public void setTarget(String targetSnapshot){
        this.targetSnapshot = targetSnapshot;
    }
}