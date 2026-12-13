package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import javax.sql.DataSource;
import java.sql.SQLException;

public final class DatabaseConfig {

    private static HikariDataSource dataSource;

    private DatabaseConfig() {
    }

    public static synchronized DataSource createDataSource() {

        if (dataSource != null && !dataSource.isClosed()) {
            return dataSource;
        }

        MysqlDataSource source = new MysqlDataSource();

        source.setURL(getRequiredVariable("DB_URL"));
        source.setUser(getRequiredVariable("DB_USER"));
        source.setPassword(getRequiredVariable("DB_PASSWORD"));

        try {
            source.setRewriteBatchedStatements(true);
            source.setSessionVariables("time_zone='+00:00'");
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not configure MySQL connection settings", e
            );
        }

        HikariConfig config = new HikariConfig();
        config.setDataSource(source);
        config.setMaximumPoolSize(4);
        config.setMinimumIdle(1);
        dataSource = new HikariDataSource(config);

        return dataSource;
    }

    public static synchronized void closeDataSource() {
        if (dataSource != null) {
            dataSource.close();
            dataSource = null;
        }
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