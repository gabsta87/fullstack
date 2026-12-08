package com.serv.database.repositories;

import com.serv.database.entities.CityAlertSent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CityAlertSentRepository extends JpaRepository<CityAlertSent, Long> {

    /** Visitors already told about this profile since {@code since}. */
    @Query("SELECT s.client.id FROM CityAlertSent s WHERE s.worker.id = :workerId AND s.sentAt > :since")
    List<UUID> findClientIdsToldSince(@Param("workerId") UUID workerId, @Param("since") Instant since);

    @Query("SELECT COUNT(s) FROM CityAlertSent s WHERE s.client.id = :clientId AND s.sentAt > :since")
    long countSentSince(@Param("clientId") UUID clientId, @Param("since") Instant since);

    @Modifying
    @Query("DELETE FROM CityAlertSent s WHERE s.sentAt < :before")
    int purgeBefore(@Param("before") Instant before);
}
