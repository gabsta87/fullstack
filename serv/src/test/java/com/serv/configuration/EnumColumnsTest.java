package com.serv.configuration;

import com.serv.support.IntegrationTest;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Enumerated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

class EnumColumnsTest extends IntegrationTest {

    @Autowired private EntityManagerFactory entityManagerFactory;

    @Test
    @DisplayName("No table lists the enum values of today: a value added later can be saved on an existing database")
    void noFrozenLists() {
        assertThat(jdbc.queryForList("SELECT check_clause FROM information_schema.check_constraints", String.class)).isEmpty();
    }

    @Test
    @DisplayName("No enum is stored in a native MySQL ENUM column, whose values are never updated either")
    void noNativeEnums() {
        assertThat(entityManagerFactory.getMetamodel().getManagedTypes())
                .flatMap(type -> Arrays.asList(type.getJavaType().getDeclaredFields()))
                .filteredOn(field -> field.isAnnotationPresent(Enumerated.class))
                .isNotEmpty()
                .allSatisfy(field -> assertThat(field.getAnnotation(JdbcTypeCode.class))
                        .as("@JdbcTypeCode(SqlTypes.VARCHAR) on %s", field).isNotNull()
                        .returns(SqlTypes.VARCHAR, JdbcTypeCode::value));
    }
}
