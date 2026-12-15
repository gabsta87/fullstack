package com.serv.configuration;

import org.hibernate.dialect.Dialect;
import org.hibernate.dialect.H2Dialect;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo;
import org.hibernate.engine.jdbc.dialect.spi.DialectResolver;

/**
 * Hibernate's usual dialects, without the CHECK constraints it adds to the enum columns of a new table
 * ({@code status IN ('A', 'B')}): {@code ddl-auto: update} never updates them, so a value added to the enum later
 * could not be saved (HTTP 500). The enum itself already limits the values. Set by
 * {@code hibernate.dialect_resolvers}; {@link SchemaUpgrades} removes the constraints of existing databases.
 */
public class NoCheckDialectResolver implements DialectResolver {

    @Override
    public Dialect resolveDialect(DialectResolutionInfo info) {
        return switch (info.getDatabaseName()) {
            case "MySQL" -> new MySQLDialect(info) {
                @Override
                public boolean supportsColumnCheck() { return false; }

                /** The one of users.user_type (kind of account) is written for the whole table. */
                @Override
                public boolean supportsTableCheck() { return false; }
            };
            case "H2" -> new H2Dialect(info) {
                @Override
                public boolean supportsColumnCheck() { return false; }

                /** The one of users.user_type (kind of account) is written for the whole table. */
                @Override
                public boolean supportsTableCheck() { return false; }
            };
            // Another database: Hibernate's own choice
            default -> null;
        };
    }
}
