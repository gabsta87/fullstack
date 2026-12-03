package com.serv.configuration;

import com.serv.common.AdminRight;
import com.serv.common.TableNames;
import com.serv.database.converters.AdminRightsConverter;
import com.serv.database.entities.Admin;
import com.serv.database.entities.VenusUser;
import com.serv.database.repositories.UserRepository;
import jakarta.persistence.EntityManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * The super admin is chosen by configuration ({@code SUPER_ADMIN_EMAIL}): at startup, the admin account with this
 * address becomes super admin, and any other super admin goes back to admin (keeping every right). Nothing changes
 * when the address is empty, except in production ({@code app.super-admin-required}), where the backend then refuses
 * to start. Only an existing admin account is promoted, never a visitor or an advertiser.
 * The account's class changes, which JPA cannot do: native SQL on the joined tables.
 */
@Slf4j
@Component
public class SuperAdminDesignation implements ApplicationRunner {

    private final String email;
    private final boolean required;
    private final UserRepository userRepository;
    private final EntityManager entityManager;

    public SuperAdminDesignation(@Value("${app.super-admin-email:}") String email,
                                 @Value("${app.super-admin-required:false}") boolean required,
                                 UserRepository userRepository, EntityManager entityManager) {
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.required = required;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        apply();
    }

    /** Also called by the tests. */
    @Transactional
    public void apply() {
        if (email.isEmpty() && required) {
            throw new IllegalStateException("app.super-admin-email (SUPER_ADMIN_EMAIL) is required in production.");
        }
        if (email.isEmpty()) {
            log.info("SUPER_ADMIN no address configured (SUPER_ADMIN_EMAIL): super admins unchanged");
            return;
        }
        Optional<VenusUser> account = userRepository.findByEmail(email);
        UUID chosen = null;
        if (account.isEmpty()) {
            log.info("SUPER_ADMIN no account has the configured address yet");
        } else if (!(account.get() instanceof Admin admin)) {
            log.warn("SECURITY account {} has the super admin address but is not an admin: not promoted", account.get().getId());
        } else {
            chosen = admin.getId();
            if (!admin.isSuperAdmin()) {
                execute("INSERT INTO " + TableNames.SUPER_ADMINS + " (id) VALUES (:id)", chosen);
                execute("UPDATE " + TableNames.USERS + " SET user_type = 'SUPER_ADMIN' WHERE id = :id", chosen);
                log.info("SECURITY admin {} promoted to super admin (SUPER_ADMIN_EMAIL)", chosen);
            }
        }
        demoteOthers(chosen);
        entityManager.flush();
        entityManager.clear();
    }

    /** Other super admins go back to admin, with every right (nothing is lost, the staff manager can reduce them). */
    private void demoteOthers(UUID chosen) {
        @SuppressWarnings("unchecked")
        List<Object> ids = entityManager.createNativeQuery("SELECT id FROM " + TableNames.SUPER_ADMINS, UUID.class)
                .getResultList();
        String allRights = new AdminRightsConverter()
                .convertToDatabaseColumn(EnumSet.allOf(AdminRight.class));
        for (Object raw : ids) {
            UUID id = (UUID) raw;
            if (id.equals(chosen)) continue;
            execute("DELETE FROM " + TableNames.SUPER_ADMINS + " WHERE id = :id", id);
            execute("UPDATE " + TableNames.USERS + " SET user_type = 'ADMIN' WHERE id = :id", id);
            entityManager.createNativeQuery("UPDATE " + TableNames.ADMINS + " SET rights = :rights WHERE id = :id")
                    .setParameter("rights", allRights).setParameter("id", id).executeUpdate();
            log.info("SECURITY super admin {} is no longer super admin (SUPER_ADMIN_EMAIL is another account)", id);
        }
    }

    private void execute(String sql, UUID id) {
        entityManager.createNativeQuery(sql).setParameter("id", id).executeUpdate();
    }
}
