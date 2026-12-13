package radio.infrastructure;

import org.flywaydb.core.Flyway;

import javax.sql.DataSource;

public final class DatabaseMigration {

    private DatabaseMigration() {
    }

    public static void migrate(DataSource dataSource) {

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load();

        flyway.migrate();
    }
}