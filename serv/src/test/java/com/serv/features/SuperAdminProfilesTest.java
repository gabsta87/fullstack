package com.serv.features;

import com.serv.configuration.SuperAdminDesignation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Staging always has admin@test.com as super admin; the production must name one (SUPER_ADMIN_EMAIL). */
class SuperAdminProfilesTest {

    private static Properties load(String file) throws Exception {
        return PropertiesLoaderUtils.loadProperties(new ClassPathResource(file));
    }

    @Test
    @DisplayName("Staging: admin@test.com, whatever SUPER_ADMIN_EMAIL says; production: SUPER_ADMIN_EMAIL, required")
    void profiles() throws Exception {
        assertThat(load("application-staging.properties").getProperty("app.super-admin-email")).isEqualTo("admin@test.com");
        Properties prod = load("application-prod.properties");
        assertThat(prod.getProperty("app.super-admin-email")).isEqualTo("${SUPER_ADMIN_EMAIL:}");
        assertThat(prod.getProperty("app.super-admin-required")).isEqualTo("true");
        assertThat(prod.getProperty("app.frontend-url")).doesNotContain("venustest");
    }

    @Test
    @DisplayName("Production without a super admin address: the backend refuses to start")
    void requiredInProduction() {
        assertThatThrownBy(() -> new SuperAdminDesignation(" ", true, null, null).apply())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SUPER_ADMIN_EMAIL");
    }
}
