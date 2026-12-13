package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;

import javax.sql.DataSource;
import java.sql.SQLException;

public final class DatabaseConfig {

    private static DataSource dataSource;

    private DatabaseConfig() {
    }

    public static synchronized DataSource createDataSource() {

        if (dataSource != null) {
            return dataSource;
        }

        MysqlDataSource source = new MysqlDataSource();

        source.setURL(getRequiredVariable("DB_URL"));
        source.setUser(getRequiredVariable("DB_USER"));
        source.setPassword(getRequiredVariable("DB_PASSWORD"));

        try {
            source.setSessionVariables("time_zone='+00:00'");
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not configure database timezone", e
            );
        }

        dataSource = source;

        return dataSource;
    }

    private static String getRequiredVariable(String name) {

        String value = System.getenv(name);

        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Missing environment variable: " + name
            );
        }

        return value;
    }
}