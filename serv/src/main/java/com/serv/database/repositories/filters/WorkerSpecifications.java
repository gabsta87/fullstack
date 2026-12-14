package com.serv.database.repositories.filters;

import com.serv.database.entities.Worker;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDate;

/**
 * Criteria for the public gallery: which advertisers a visitor may see (adult, not locked, banned, expired, hidden
 * or invalid, terms accepted or still in the grace period).
 */
public class WorkerSpecifications {

    public static Specification<Worker> isValidProfile() {
        return (root, query, cb) -> {
            LocalDate maxBirthDate = LocalDate.now().minusYears(18);

            return cb.and(
                    cb.lessThanOrEqualTo(root.<LocalDate>get("birthdate"), maxBirthDate), // Majeur (âge >= 18)
                    cb.isNotNull(root.get("ageCertifiedAt")),                  // age certified from identity documents
                    cb.isNull(root.get("closedAt")),                           // account not closed
                    cb.isNotNull(root.get("phoneVerifiedAt")),                 // number confirmed by SMS
                    cb.equal(root.get("isLocked"), false),                     // !isLocked()
                    cb.equal(root.get("isBanned"), false),                     // !isBanned()
                    cb.equal(root.get("isExpired"), false),                    // !isExpired()
                    cb.equal(root.get("isHidden"), false),                     // !isHidden()
                    cb.equal(root.get("isInvalid"), false),                    // !isInvalid()
                    // current worker terms accepted, or a new version published less than the allowed delay ago
                    cb.or(cb.equal(root.get("termsAccepted"), true),
                            cb.greaterThan(root.<java.time.Instant>get("termsGraceUntil"), java.time.Instant.now()))
            );
        };
    }
}