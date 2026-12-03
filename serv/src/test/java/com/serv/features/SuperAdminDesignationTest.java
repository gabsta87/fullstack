package com.serv.features;

import com.serv.common.AdminRight;
import com.serv.common.UserRole;
import com.serv.configuration.SuperAdminDesignation;
import com.serv.database.entities.Admin;
import com.serv.database.entities.VenusUser;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import static org.assertj.core.api.Assertions.assertThat;

/** SUPER_ADMIN_EMAIL only gives a deployment its first super admin; once there is one, startup changes nothing. */
@TestPropertySource(properties = "app.super-admin-email= Boss@Venus.test ")
class SuperAdminDesignationTest extends IntegrationTest {

    @Autowired private SuperAdminDesignation designation;

    @Test
    @DisplayName("No super admin yet: the configured admin is promoted (idempotent)")
    void promotes() {
        Admin boss = createAdmin("boss@venus.test", AdminRight.MODERATION);

        designation.apply();
        assertThat(reload(boss).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(reload(boss).effectiveRights()).hasSize(4);

        designation.apply();
        assertThat(reload(boss).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM super_admin", Integer.class)).isEqualTo(1);
    }

    @Test
    @DisplayName("Super admins already there (several possible): nobody is promoted nor demoted")
    void existingSuperAdminsKept() {
        Admin boss = createAdmin("boss@venus.test", AdminRight.MODERATION);
        Admin first = createSuperAdmin("first@venus.test");
        Admin second = createSuperAdmin("second@venus.test");

        designation.apply();

        assertThat(reload(boss).getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(reload(first).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(reload(second).getRole()).isEqualTo(UserRole.SUPER_ADMIN);
    }

    @Test
    @DisplayName("No account with that address: a locked super admin is created and invited")
    void createsAndInvites() {
        designation.apply();

        VenusUser boss = userRepository.findByEmail("boss@venus.test").orElseThrow();
        assertThat(boss.getRole()).isEqualTo(UserRole.SUPER_ADMIN);
        assertThat(boss.isLocked()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM password_reset_token WHERE user_id = ?", Integer.class,
                boss.getId())).isEqualTo(1);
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
