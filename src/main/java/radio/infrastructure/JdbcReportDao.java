package radio.infrastructure;

import radio.model.domain.DailyPlayCount;
import radio.model.domain.MissedAdvert;
import radio.model.domain.OwnerAirtime;
import radio.model.domain.ScheduledAdvert;
import radio.persistence.ReportDao;

import javax.sql.DataSource;
import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

public class JdbcReportDao implements ReportDao {
    private final DataSource dataSource;

    public JdbcReportDao(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<DailyPlayCount> findDailyPlayCounts() {
        String sql = """
                SELECT item_id, play_date, play_count
                FROM plays_per_item_per_day
                ORDER BY item_id, play_date
                """;

        List<DailyPlayCount> results = new ArrayList<>();

        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {

            while (rows.next()) {
                results.add(new DailyPlayCount(
                        rows.getLong("item_id"),
                        rows.getObject("play_date", LocalDate.class),
                        rows.getLong("play_count")
                ));
            }

            return results;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read daily play counts", e);
        }
    }

    @Override
    public List<OwnerAirtime> findOwnerAirtime() {
        String sql = """
                SELECT owner, total_airtime_ms
                FROM airtime_per_owner
                ORDER BY owner
                """;

        List<OwnerAirtime> results = new ArrayList<>();

        try (var connection = dataSource.getConnection();
             var statement = connection.prepareStatement(sql);
             var rows = statement.executeQuery()) {

            while (rows.next()) {
                results.add(new OwnerAirtime(
                        rows.getString("owner"),
                        rows.getLong("total_airtime_ms")
                ));
            }

            return results;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read owner airtime", e);
        }
    }

    @Override
    public void saveSchedule(List<ScheduledAdvert> schedule) {

        if (schedule.isEmpty()) {
            return;
        }

        String sql = """
            INSERT INTO advert_schedule (item_id, scheduled_at)
            VALUES (?, ?)
            """;

        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (ScheduledAdvert advert : schedule) {

                    statement.setLong(1, advert.itemId());
                    statement.setTimestamp(
                            2,
                            Timestamp.from(advert.scheduledAt()),
                            Calendar.getInstance(TimeZone.getTimeZone("UTC"))
                    );
                    statement.addBatch();

                }

                statement.executeBatch();
                connection.commit();

            } catch (SQLException | RuntimeException e) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    e.addSuppressed(rollbackFailure);
                }
                throw e;
            }

        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not save advertisement schedule", e
            );
        }
    }

    @Override
    public List<MissedAdvert> findMissedAdverts() {

        String sql = """
            SELECT schedule_id, item_id, title,
                   owner, scheduled_at
            FROM missed_adverts
            ORDER BY scheduled_at, schedule_id
            """;

        List<MissedAdvert> results = new ArrayList<>();

        Calendar utc = Calendar.getInstance(
                TimeZone.getTimeZone("UTC")
        );

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {

            while (rows.next()) {

                MissedAdvert advert = new MissedAdvert(
                        rows.getLong("schedule_id"),
                        rows.getLong("item_id"),
                        rows.getString("title"),
                        rows.getString("owner"),
                        rows.getTimestamp(
                                "scheduled_at", utc
                        ).toInstant()
                );

                results.add(advert);
            }

            return results;

        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not retrieve missed advertisements", e
            );
        }
    }

}
