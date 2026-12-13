package com.serv.database.repositories;

import com.serv.database.entities.IdentityDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IdentityDocumentRepository extends JpaRepository<IdentityDocument, Long> {

    /** Every sending of an advertiser, most recent first. */
    List<IdentityDocument> findByWorkerIdOrderBySubmittedAtDesc(UUID workerId);

    Optional<IdentityDocument> findFirstByWorkerIdOrderBySubmittedAtDesc(UUID workerId);

    boolean existsByWorkerId(UUID workerId);
}
