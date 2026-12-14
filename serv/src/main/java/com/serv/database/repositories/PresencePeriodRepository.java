package com.serv.database.repositories;

import com.serv.database.entities.PresencePeriod;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface PresencePeriodRepository extends JpaRepository<PresencePeriod, Long> {

    /** Stays planned in zones about to be deleted (a forecast only: they go with the zone). */
    @Modifying
    @Query("DELETE FROM PresencePeriod p WHERE p.zone.id IN :zoneIds")
    int deleteByZoneIds(@Param("zoneIds") List<Integer> zoneIds);
}
