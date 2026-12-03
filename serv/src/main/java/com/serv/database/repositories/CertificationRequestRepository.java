package com.serv.database.repositories;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.CertificationRequest;
import com.serv.database.entities.Worker;
import lombok.NonNull;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CertificationRequestRepository extends JpaRepository<CertificationRequest, Long> {

    Optional<CertificationRequest> findByWorker(Worker worker);

    List<CertificationRequest> findByStatus(CertificationStatus status);

    /** Requests waiting for an admin (dashboard counter). */
    long countByStatus(CertificationStatus status);

    void deleteByWorkerId(UUID workerId);

    /** The reviews an admin had open go back to the other admins (their account is being deleted). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE CertificationRequest r SET r.lockedByAdmin = null, r.underReview = false WHERE r.lockedByAdmin.id = :adminId")
    void releaseReviewsOf(@Param("adminId") UUID adminId);

    @NonNull
    List<CertificationRequest> findAll();
}
