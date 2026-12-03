package com.serv.features;

import com.serv.configuration.SuperAdminDesignation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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

    /** A database without any super admin. */
    private static EntityManager noSuperAdmin() {
        EntityManager em = mock(EntityManager.class);
        Query count = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(count);
        when(count.getSingleResult()).thenReturn(0L);
        return em;
    }

    @Test
    @DisplayName("Production with neither a super admin nor an address: the backend refuses to start")
    void requiredInProduction() {
        assertThatThrownBy(() -> new SuperAdminDesignation(" ", true, null, noSuperAdmin(), null, null).apply())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SUPER_ADMIN_EMAIL");
    }
}
