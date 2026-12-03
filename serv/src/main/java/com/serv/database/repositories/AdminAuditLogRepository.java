package com.serv.database.repositories;

import com.serv.database.entities.AdminAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface AdminAuditLogRepository  extends JpaRepository<AdminAuditLog, Integer> {

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AdminAuditLog l SET l.userTarget = null WHERE l.userTarget.id = :userId")
    void nullifyUserTarget(@Param("userId") UUID userId);

    /** An admin's account is deleted: their entries stay, signed with the id and name they had. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AdminAuditLog l SET l.formerAdminId = :formerId, l.formerAdminName = :name, l.admin = null "
            + "WHERE l.admin.id = :adminId")
    void detachAdmin(@Param("adminId") UUID adminId, @Param("formerId") String formerId, @Param("name") String name);
}
