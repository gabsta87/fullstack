package com.serv.database.repositories;

import com.serv.common.CertificationStatus;
import com.serv.database.entities.CertificationRequest;
import com.serv.database.entities.Worker;
import lombok.NonNull;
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

    @NonNull
    List<CertificationRequest> findAll();
}
