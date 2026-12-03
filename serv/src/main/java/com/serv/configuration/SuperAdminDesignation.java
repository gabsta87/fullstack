package com.serv.configuration;

import com.serv.common.TableNames;
import com.serv.database.entities.Admin;
import com.serv.database.entities.Email;
import com.serv.database.entities.SuperAdmin;
import com.serv.database.entities.VenusUser;
import com.serv.database.repositories.UserRepository;
import com.serv.services.PasswordResetService;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * First super admin of a deployment, chosen by configuration ({@code SUPER_ADMIN_EMAIL}, per profile). Only used while
 * there is no super admin at all: as soon as one exists (or several, invited by a super admin), startup changes nothing,
 * whatever the address says. Without a super admin, the admin account with this address is promoted; if there is no
 * account yet, a super admin account is created and invited by email (first password chosen through the link).
 * A visitor or an advertiser with this address is never promoted. In production ({@code app.super-admin-required})
 * the backend refuses to start with neither a super admin nor an address.
 * The account's class changes, which JPA cannot do: native SQL on the joined tables.
 */
@Slf4j
@Component
public class SuperAdminDesignation implements ApplicationRunner {

    private final String email;
    private final boolean required;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final PasswordResetService passwordResetService;
    private final TransactionTemplate transaction;

    public SuperAdminDesignation(@Value("${app.super-admin-email:}") String email,
                                 @Value("${app.super-admin-required:false}") boolean required,
                                 UserRepository userRepository, EntityManager entityManager,
                                 PasswordResetService passwordResetService,
                                 PlatformTransactionManager transactionManager) {
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.required = required;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.passwordResetService = passwordResetService;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public void run(ApplicationArguments args) {
        apply();
    }

    /** Also called by the tests. The invitation email leaves once the account is saved: a mail failure never undoes it. */
    public void apply() {
        if (email.isEmpty() && required && superAdminCount() == 0) {
            throw new IllegalStateException(
                    "No super admin yet: app.super-admin-email (SUPER_ADMIN_EMAIL) is required in production.");
        }
        SuperAdmin invited = transaction.execute(status -> designate());
        if (invited == null) return;
        try {
            passwordResetService.createTokenAndSendEmail(invited, true);
            log.info("SECURITY first super admin {} invited by email", invited.getId());
        } catch (RuntimeException e) {
            // The account stays; "forgot password" sends a new link once the mail server works
            log.warn("SUPER_ADMIN invitation email not sent for {}: {}", invited.getId(), e.getClass().getSimpleName());
        }
    }

    /** @return the account created for the address, to invite; null otherwise */
    private SuperAdmin designate() {
        if (superAdminCount() > 0) {
            log.info("SUPER_ADMIN super admin(s) already present: SUPER_ADMIN_EMAIL not used");
            return null;
        }
        if (email.isEmpty()) {
            log.info("SUPER_ADMIN no super admin and no address configured (SUPER_ADMIN_EMAIL)");
            return null;
        }
        Email address;
        try {
            address = new Email(email);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("app.super-admin-email (SUPER_ADMIN_EMAIL) is not a valid address.");
        }
        Optional<VenusUser> account = userRepository.findByEmail(address.getValue());
        SuperAdmin created = null;
        if (account.isEmpty()) {
            created = create(address);
        } else if (!(account.get() instanceof Admin admin)) {
            log.warn("SECURITY account {} has the super admin address but is not an admin: not promoted", account.get().getId());
        } else {
            UUID id = admin.getId();
            execute("INSERT INTO " + TableNames.SUPER_ADMINS + " (id) VALUES (:id)", id);
            execute("UPDATE " + TableNames.USERS + " SET user_type = 'SUPER_ADMIN' WHERE id = :id", id);
            log.info("SECURITY admin {} promoted to first super admin (SUPER_ADMIN_EMAIL)", id);
        }
        entityManager.flush();
        entityManager.clear();
        return created;
    }

    /** No account yet: a locked super admin, activated by the invitation link (same flow as an invited admin). */
    private SuperAdmin create(Email address) {
        SuperAdmin boss = new SuperAdmin();
        boss.setEmail(address);
        boss.setUsername(address.getValue());
        boss.setLocked(true);
        boss.setPendingActivation(true);
        boss.setPassword("PENDING_ACTIVATION_" + UUID.randomUUID()); // Not a valid BCrypt hash: nobody can log in with it
        userRepository.save(boss);
        log.info("SECURITY first super admin {} created (SUPER_ADMIN_EMAIL)", boss.getId());
        return boss;
    }

    private long superAdminCount() {
        return ((Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM " + TableNames.SUPER_ADMINS)
                .getSingleResult()).longValue();
    }

    private void execute(String sql, UUID id) {
        entityManager.createNativeQuery(sql).setParameter("id", id).executeUpdate();
    }
}
