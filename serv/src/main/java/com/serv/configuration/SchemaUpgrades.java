package com.serv.configuration;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.DatabaseMetaData;
import java.util.List;
import java.util.Locale;

/**
 * Schema changes that {@code ddl-auto: update} does not make on an existing MySQL database: it adds tables and
 * columns, but never relaxes a NOT NULL. Each change checks the current schema first, so it runs once and is
 * harmless afterwards (and on a new database, already created right by Hibernate).
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SchemaUpgrades implements ApplicationRunner {

    /** Columns that became optional: table, column. */
    static final List<String[]> NOW_NULLABLE = List.of(
            // An admin's account can be deleted: their log entries stay, without the link (former_admin_id / name)
            new String[]{"admin_audit_logs", "admin_id"}
    );

    private final JdbcTemplate jdbc;

    public SchemaUpgrades(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        String product = jdbc.execute((java.sql.Connection c) -> {
            DatabaseMetaData meta = c.getMetaData();
            return meta.getDatabaseProductName();
        });
        if (product == null || !product.toLowerCase(Locale.ROOT).contains("mysql")) return;
        for (String[] column : NOW_NULLABLE) {
            makeNullable(column[0], column[1]);
        }
    }

    private void makeNullable(String table, String column) {
        List<String> types = jdbc.queryForList(
                "SELECT column_type FROM information_schema.columns WHERE table_schema = DATABASE() "
                        + "AND table_name = ? AND column_name = ? AND is_nullable = 'NO'",
                String.class, table, column);
        if (types.isEmpty()) return;
        // Names come from the constant list above, never from outside; the type is the column's own
        jdbc.execute("ALTER TABLE `" + table + "` MODIFY `" + column + "` " + types.getFirst() + " NULL");
        log.info("SCHEMA {}.{} is now optional", table, column);
    }
}
