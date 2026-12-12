package com.serv.features;

import com.serv.services.DirectoryMergeMigration;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/** Leftovers of the separate directory service (pseudonym column, pairing table) are removed at startup. */
class DirectoryMergeMigrationTest extends IntegrationTest {

    @Autowired private DirectoryMergeMigration migration;

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("Drops the old author_ref column and directory_config table; running again changes nothing")
    void dropsLeftovers() throws Exception {
        jdbc.execute("ALTER TABLE directory_access ADD COLUMN author_ref VARCHAR(64) NOT NULL DEFAULT 'x'");
        jdbc.execute("CREATE TABLE directory_config (id INT PRIMARY KEY, url VARCHAR(255))");

        migration.run(null);
        migration.run(null);

        assertThat(count("SELECT COUNT(*) FROM information_schema.columns WHERE LOWER(table_name) = 'directory_access' "
                + "AND LOWER(column_name) = 'author_ref'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) = 'directory_config'")).isZero();
        assertThat(count("SELECT COUNT(*) FROM information_schema.tables WHERE LOWER(table_name) = 'directory_access'")).isEqualTo(1);
    }
}
