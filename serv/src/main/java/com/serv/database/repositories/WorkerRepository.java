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

    @Query("SELECT MAX(w.galleryPositionPriority) FROM Worker w ")
    Integer findMaxGalleryPositionPriority();

    // TODO check logic
    @Query("""
    SELECT w FROM Worker w
    WHERE (w.hasBeenActiveToday = true OR w.isAvailable = true)
      AND w.isInvalid = false
      AND w.isBanned = false
      AND w.isExpired = false
      AND w.isHidden = false
      AND w.isLocked = false
      AND w.termsAccepted = true
    """)
    List<Worker> findValidActiveOrAvailableWorkers();

    /** Advertisers declaring an age under 18 (born after {@code adultBirthdateLimit}) whom no admin banned yet. */
    @Query("SELECT COUNT(w) FROM Worker w WHERE w.birthdate > :adultBirthdateLimit AND w.isBanned = false")
    long countMinorsNotBanned(@Param("adultBirthdateLimit") java.time.LocalDate adultBirthdateLimit);

    int countByGeographicZoneId(int id);

    long countByGeographicZoneIdIn(List<Integer> ids);


    /** Certifications approved before their end date was stored (see CertificationDatesMigration). */
    List<Worker> findByCertifiedAtIsNotNullAndCertificationExpiresAtIsNull();

    /** A new version of the worker terms in this language: every advertiser who accepted it there must accept again. */
    @Modifying(flushAutomatically = true)
    @Query("UPDATE Worker w SET w.termsAccepted = false WHERE w.termsLanguage = :language AND w.termsAccepted = true")
    int clearTermsAcceptance(@Param("language") String language);
}
