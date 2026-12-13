package com.serv.database.repositories;

import com.serv.database.entities.DirectoryAccess;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DirectoryAccessRepository extends JpaRepository<DirectoryAccess, UUID> {

    /** Locks the row while a rating is sent, so two quick ratings cannot both pass the waiting time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM DirectoryAccess a WHERE a.workerId = :workerId")
    Optional<DirectoryAccess> lockByWorkerId(@Param("workerId") UUID workerId);

    /** Advertisers whose pseudo or e-mail matches (lower-case LIKE pattern, "!" escapes), for the moderation search. */
    @Query("SELECT w.id FROM Worker w "
            + "WHERE LOWER(w.username) LIKE :pattern ESCAPE '!' OR LOWER(w.email.value) LIKE :pattern ESCAPE '!' "
            + "ORDER BY w.id")
    List<UUID> findWorkerIdsByNameOrEmail(@Param("pattern") String pattern, Pageable pageable);
}
