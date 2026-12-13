package radio.infrastructure;

import javax.sql.DataSource;

public class DatabaseConnectionCheck {

    public static void main(String[] args) {

        DataSource dataSource =
                DatabaseConfig.createDataSource();

        try {
            DatabaseMigration.migrate(dataSource);
            System.out.println("Database initialized successfully!");
        } finally {
            DatabaseConfig.closeDataSource();
        }
    }
}