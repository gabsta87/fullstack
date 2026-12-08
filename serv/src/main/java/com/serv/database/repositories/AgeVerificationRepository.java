package com.serv.database.repositories;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.AgeVerification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgeVerificationRepository extends JpaRepository<AgeVerification, Long> {

    Optional<AgeVerification> findByWorkerId(UUID workerId);

    /** The queue of the admins, oldest first. */
    @EntityGraph(attributePaths = {"worker", "lockedByAdmin"})
    List<AgeVerification> findByStatusOrderByCreatedAtAsc(CertificationStatus status);

    long countByStatus(CertificationStatus status);

    /** The reviews an admin had open go back to the other admins (their account is being deleted). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE AgeVerification v SET v.lockedByAdmin = null, v.lockedAt = null WHERE v.lockedByAdmin.id = :adminId")
    void releaseReviewsOf(@Param("adminId") UUID adminId);
}
