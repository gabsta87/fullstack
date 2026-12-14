package com.serv.services;

import com.serv.database.entities.Admin;
import com.serv.database.entities.Client;
import com.serv.database.entities.VenusUser;
import com.serv.database.entities.Worker;
import com.serv.database.repositories.*;
import com.serv.dto.AdminAuditLogDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;

/**
 * Deletes an account and its personal data (media files, collections, requests, support tickets, tokens), in the
 * order the foreign keys need. An admin's audit entries stay, signed with the id and name they had.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class UserCleanupService {

    private final MediaStorageService storageService;
    private final CertificationRequestRepository certificationRequestRepository;
    private final com.serv.database.repositories.AgeVerificationRepository ageVerificationRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final AdminAuditLogRepository adminAuditLogRepository;
    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final SupportTicketRepository supportTicketRepository;
    private final SupportMessageRepository supportMessageRepository;
    private final DirectoryAccessRepository directoryAccessRepository;
    private final com.serv.database.repositories.DirectoryRatingRepository directoryRatingRepository;
    private final LegalTextRepository legalTextRepository;
    private final AdminConversationService adminConversationService;
    private final com.serv.database.repositories.AvailabilityAlertRepository availabilityAlertRepository;

    /**
     * Closes an advertiser's account instead of deleting it: the identity documents of the age certification must be
     * kept for {@link Worker#IDENTITY_RETENTION} after the closure (legal obligation). Everything else is erased now
     * (media, profile texts and phone, comments, services, certification requests, directory access, support
     * conversations, password reset tokens); the e-mail, pseudo, birthdate and dates stay with the documents, for the
     * admins. A closed account cannot log in; {@link IdentityRetentionCleanup} deletes it once the period is over.
     */
    @Transactional
    public void closeWorker(Worker worker) {
        try {
            storageService.deleteAllExceptIdentityDocuments(worker.getId());
        } catch (IOException e) {
            log.error("Could not delete the files of worker {}: account not closed", worker.getId(), e);
            throw new IllegalStateException("Could not delete the files of the account.", e);
        }
        worker.setMainPhoto(null);
        worker.setLastCertificationRequest(null);
        userRepository.save(worker);
        clientRepository.removeWorkerFromAllFavorites(worker.getId());
        worker.getPhotos().clear();
        worker.getVideos().clear();
        worker.getComments().clear();
        worker.getServices().clear();
        worker.getSpokenLanguages().clear();
        worker.getGalleryRefreshes().clear();
        worker.setDescription(null);
        worker.setShortDescription(null);
        worker.setAddress(null);
        worker.getPresencePeriods().clear();
        worker.setPhone(null);
        worker.setPhoneVerifiedAt(null);
        worker.clearPendingPhone();
        worker.setActive(false);
        worker.setHidden(true);
        worker.setLocked(true);
        worker.setClosedAt(java.time.Instant.now());
        worker.revokeTokens();
        userRepository.save(worker);
        certificationRequestRepository.deleteByWorkerId(worker.getId());
        directoryRatingRepository.clearAuthor(worker.getId());
        directoryAccessRepository.deleteById(worker.getId());
        availabilityAlertRepository.deleteByWorkerIdBulk(worker.getId());
        supportTicketRepository.deleteAll(supportTicketRepository.findByAuthorId(worker.getId()));
        passwordResetTokenRepository.deleteAllByUserId(worker.getId());
        log.info("Worker account {} closed: identity documents kept", worker.getId());
    }

    @Transactional
    public void deleteUserCompletely(VenusUser user) {
        // 1. Cleanup specific to the user type
        if (user instanceof Client client) {
            // Clear the join tables (ManyToMany / OneToMany) to avoid FK violations
            client.getFavorites().clear();
            client.getPreferredServices().clear();
            client.getPreferredLanguages().clear();
            userRepository.save(client); // Updates the join tables
        }
        else if (user instanceof Worker worker) {
            // Delete the user's media directory from disk
            try {
                storageService.deleteAllForUser(worker.getId());
            } catch (IOException e) {
                log.error("Could not delete the files of worker {}: account kept", worker.getId(), e);
                return;
            }

            // Clear the collections (cascade ALL + orphanRemoval removes the rows)
            worker.setMainPhoto(null);
            worker.setLastCertificationRequest(null);
            userRepository.save(worker);

            clientRepository.removeWorkerFromAllFavorites(worker.getId());

            worker.getPhotos().clear();
            worker.getVideos().clear();
            worker.getComments().clear();
            worker.getServices().clear();
            userRepository.save(worker);
            certificationRequestRepository.deleteByWorkerId(worker.getId());
            // Phone directory: the ratings stay, without an author
            directoryRatingRepository.clearAuthor(worker.getId());
            directoryAccessRepository.deleteById(worker.getId());
        }

        // 2. Cleanup common to every user type
        // The user's support conversations are personal data: deleted with the account (messages cascade).
        supportTicketRepository.deleteAll(supportTicketRepository.findByAuthorId(user.getId()));
        if (user instanceof Admin) {
            // An admin's replies stay in the users' conversations, without the link to the deleted account
            supportMessageRepository.clearAuthor(user.getId());
            supportTicketRepository.clearHandledBy(user.getId());
            // What the admin did stays in the logs, signed with the id and name they had; nothing else keeps a link
            // to the account, so an address registered again starts with no right at all
            adminAuditLogRepository.detachAdmin(user.getId(), user.getId().toString(), AdminAuditLogDTO.displayName(user));
            certificationRequestRepository.releaseReviewsOf(user.getId());
            ageVerificationRepository.releaseReviewsOf(user.getId());
            legalTextRepository.clearAuthor(user.getId());
            adminConversationService.detach((Admin) user);
        }
        adminAuditLogRepository.nullifyUserTarget(user.getId());
        passwordResetTokenRepository.deleteAllByUserId(user.getId());

        // 3. Delete the user (VenusUser and subclass tables)
        userRepository.delete(user);
        log.info("Account {} ({}) deleted with all its data", user.getId(), user.getRole());
    }
}
