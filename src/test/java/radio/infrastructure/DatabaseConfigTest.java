package radio.infrastructure;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.sql.DataSource;
import java.sql.Connection;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigTest {

    @Test
    @EnabledIfEnvironmentVariable(
            named = "GITHUB_ACTIONS",
            matches = "true"
    )
    void connectsToDatabaseAndRunsMigrations() throws Exception {

        DataSource dataSource = DatabaseConfig.createDataSource();

        DatabaseMigration.migrate(dataSource);

        try (Connection connection = dataSource.getConnection()) {

            assertTrue(connection.isValid(5));

            assertEquals(
                    "radio_ci",
                    connection.getCatalog()
            );

            try (var statement = connection.createStatement();
                 var rows = statement.executeQuery("""
                         SELECT COUNT(*)
                         FROM flyway_schema_history
                         WHERE success = 1
                         """)) {

                assertTrue(rows.next());
                assertTrue(rows.getInt(1) >= 5);
            }
        }
    }
}