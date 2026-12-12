package com.serv.services;

import com.serv.common.TableNames;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Idempotent, at startup: the phone directory used to be a separate service, paired by key, whose authors were
 * pseudonyms. Now in this backend, the leftovers {@code ddl-auto: update} never removes go away: the pseudonym column
 * of {@code directory_access} (NOT NULL, it would refuse every new row) and the pairing table.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DirectoryMergeMigration implements ApplicationRunner {

    static final String OLD_CONFIG_TABLE = "directory_config";
    static final String OLD_AUTHOR_COLUMN = "author_ref";

    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        if (columnExists(TableNames.DIRECTORY_ACCESS, OLD_AUTHOR_COLUMN)) {
            jdbc.execute("ALTER TABLE " + TableNames.DIRECTORY_ACCESS + " DROP COLUMN " + OLD_AUTHOR_COLUMN);
            log.info("Directory: dropped the old pseudonym column of {}", TableNames.DIRECTORY_ACCESS);
        }
        if (tableExists(OLD_CONFIG_TABLE)) {
            jdbc.execute("DROP TABLE " + OLD_CONFIG_TABLE);
            log.info("Directory: dropped the old pairing table");
        }
    }

    private boolean tableExists(String table) throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData meta = c.getMetaData();
            for (String name : new String[]{table, table.toUpperCase()}) {
                try (ResultSet rs = meta.getTables(c.getCatalog(), null, name, new String[]{"TABLE"})) {
                    if (rs.next()) return true;
                }
            }
            return false;
        }
    }

    private boolean columnExists(String table, String column) throws SQLException {
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData meta = c.getMetaData();
            for (String[] names : new String[][]{{table, column}, {table.toUpperCase(), column.toUpperCase()}}) {
                try (ResultSet rs = meta.getColumns(c.getCatalog(), null, names[0], names[1])) {
                    if (rs.next()) return true;
                }
            }
            return false;
        }
    }
}
