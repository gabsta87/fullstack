package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.common.UserRole;
import com.serv.configuration.SuperAdminDesignation;
import com.serv.database.entities.Admin;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** SUPER_ADMIN_EMAIL: that admin account becomes super admin at startup, the others go back to admin. */
@TestPropertySource(properties = "app.super-admin-email= Boss@Venus.test ")
class SuperAdminDesignationTest extends IntegrationTest {

    @Autowired private SuperAdminDesignation designation;

    @Test
    @DisplayName("The configured admin is promoted; a previous super admin becomes an admin with every right")
    void promotes() {
        Admin boss = createAdmin("boss@venus.test", AdminRight.MODERATION);
        Admin former = createSuperAdmin("former@venus.test");

        designation.apply();

        assertThat(reload(boss).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(reload(boss).effectiveRights()).hasSize(4);
        Admin demoted = reload(former);
        assertThat(demoted.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(demoted.effectiveRights()).containsExactlyInAnyOrder(AdminRight.values());

        // Idempotent
        designation.apply();
        assertThat(reload(boss).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
    }

    @Test
    @DisplayName("A visitor or an advertiser with that address is never promoted")
    void onlyAdmins() {
        createClient("boss@venus.test");
        designation.apply();
        assertThat(userRepository.findByEmail("boss@venus.test").orElseThrow().getRole()).isEqualTo(UserRole.CLIENT);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM super_admin", Integer.class)).isZero();
    }
}
