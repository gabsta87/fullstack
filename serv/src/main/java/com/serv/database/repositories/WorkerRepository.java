package com.serv.database.repositories;

import com.serv.database.entities.Worker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface WorkerRepository extends JpaRepository<Worker, UUID>, JpaSpecificationExecutor<Worker> {

    /** The worker, locked until the end of the transaction (counts that must not race, e.g. refreshes). */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM Worker w WHERE w.id = :id")
    Optional<Worker> findForUpdate(@Param("id") UUID id);

    @NonNull
    Optional<Worker> findById(@NonNull UUID id);

    @Query("SELECT w FROM Worker w LEFT JOIN FETCH w.photos WHERE w.id = :id")
    Optional<Worker> findByIdWithPhotos(@Param("id") UUID id);

    /** Profiles from before the inactivity rule: their clock starts now (see InactivityClockMigration). */
    @Modifying
    @Query("UPDATE Worker w SET w.lastRefreshed = :now WHERE w.lastRefreshed IS NULL")
    int startInactivityClock(@Param("now") java.time.Instant now);

    /** Profiles never announced to city alerts (see CityArrivalMigration). */
    List<Worker> findByAnnouncedZoneIdIsNullAndGeographicZoneIsNotNull();

    @Query("SELECT MAX(w.galleryPositionPriority) FROM Worker w ")
    Integer findMaxGalleryPositionPriority();

    /** Advertisers declaring an age under 18 (born after {@code adultBirthdateLimit}) whom no admin banned yet. */
    @Query("SELECT COUNT(w) FROM Worker w WHERE w.birthdate > :adultBirthdateLimit AND w.isBanned = false")
    long countMinorsNotBanned(@Param("adultBirthdateLimit") java.time.LocalDate adultBirthdateLimit);

    int countByGeographicZoneId(int id);

    long countByGeographicZoneIdIn(List<Integer> ids);


    /** Certifications approved before their end date was stored (see CertificationDatesMigration). */
    List<Worker> findByCertifiedAtIsNotNullAndCertificationExpiresAtIsNull();

    /**
     * A new version of the worker terms in this language: every advertiser who accepted it there must accept again,
     * their profile staying public until {@code graceUntil} (null: hidden at once).
     */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Worker w SET w.termsAccepted = false, w.termsGraceUntil = :graceUntil "
            + "WHERE w.termsLanguage = :language AND w.termsAccepted = true")
    int clearTermsAcceptance(@Param("language") String language, @Param("graceUntil") java.time.Instant graceUntil);

    /** Closed accounts whose closure is older than the given instant (identity retention period over). */
    List<Worker> findByClosedAtBefore(java.time.Instant limit);
}
