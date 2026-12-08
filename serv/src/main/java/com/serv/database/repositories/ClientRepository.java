package com.serv.database.repositories;

import com.serv.common.TableNames;

import com.serv.database.entities.Client;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ClientRepository extends JpaRepository<Client, UUID> {

    @NonNull
    Optional<Client> findById(@NonNull UUID Id);

    /** Visitors with a city alert on one of these zones (banned accounts get nothing). */
    @Query("SELECT c FROM Client c WHERE c.alertZone.id IN :zoneIds AND c.isBanned = false")
    java.util.List<Client> findWithAlertOn(@Param("zoneIds") java.util.Collection<Integer> zoneIds);

    Optional<Client> findByAlertUnsubscribeToken(String token);

    /** A zone is deleted: the alerts set on it end. */
    @Modifying
    @Query("UPDATE Client c SET c.alertZone = null WHERE c.alertZone.id IN :zoneIds")
    int clearAlertsOn(@Param("zoneIds") java.util.Collection<Integer> zoneIds);

    @Modifying
    @Query(value = "DELETE FROM " + TableNames.CLIENT_FAVORITES + " WHERE worker_id = :workerId", nativeQuery = true)
    void removeWorkerFromAllFavorites(@Param("workerId") UUID workerId);

}
