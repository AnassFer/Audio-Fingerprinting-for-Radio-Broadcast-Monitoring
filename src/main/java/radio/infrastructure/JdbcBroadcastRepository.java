package radio.infrastructure;

import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.persistence.BroadcastRepository;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.TimeZone;

public class JdbcBroadcastRepository implements BroadcastRepository {
    private final DataSource dataSource;

    public JdbcBroadcastRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void saveRecording(Recording recording) {
        try (Connection connection = dataSource.getConnection()) {
            insertRecording(connection, recording);
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save recording " + recording.id(), e);
        }
    }

    private void insertRecording(Connection connection, Recording recording) throws SQLException {
        String sql = """
                INSERT INTO recordings (id, audio_path, started_at)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, recording.id());
            statement.setString(2, recording.audioPath().toString());
            statement.setTimestamp(
                    3,
                    Timestamp.from(recording.startedAt()),
                    Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            );
            statement.executeUpdate();
        }
    }

    @Override
    public void saveDetection(Detection detection) {
        try (Connection connection = dataSource.getConnection()) {
            insertDetection(connection, detection);
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not save detection for recording " + detection.recordingId(), e);
        }
    }

    private void insertDetection(Connection connection, Detection detection) throws SQLException {
        String sql = """
                INSERT INTO detections (recording_id, item_id, start_ms, end_ms, confidence)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, detection.recordingId());
            statement.setLong(2, detection.itemId());
            statement.setLong(3, detection.startMs());
            statement.setLong(4, detection.endMs());
            statement.setDouble(5, detection.confidence());
            statement.executeUpdate();
        }
    }

    @Override
    public void saveScan(Recording recording, List<Detection> detections) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                insertRecording(connection, recording);
                for (Detection detection : detections) {
                    insertDetection(connection, detection);
                }
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not save the scan for " + recording.audioPath().getFileName(), failure);
        }
    }

    @Override
    public List<Detection> findDetections(long recordingId) {
        String sql = """
                SELECT recording_id, item_id, start_ms, end_ms, confidence
                FROM detections
                WHERE recording_id = ?
                ORDER BY start_ms, id
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, recordingId);

            List<Detection> detections = new ArrayList<>();
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    detections.add(new Detection(
                            rows.getLong("recording_id"),
                            rows.getLong("item_id"),
                            rows.getLong("start_ms"),
                            rows.getLong("end_ms"),
                            rows.getDouble("confidence")
                    ));
                }
            }
            return detections;
        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not read detections for recording " + recordingId, e);
        }
    }

    @Override
    public List<Recording> findAllRecordings() {

        String sql = """
            SELECT id, audio_path, started_at
            FROM recordings
            ORDER BY started_at DESC, id DESC
            """;

        List<Recording> recordings = new ArrayList<>();

        Calendar utc = Calendar.getInstance(
                TimeZone.getTimeZone("UTC")
        );

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {

            while (rows.next()) {

                recordings.add(new Recording(
                        rows.getLong("id"),
                        Path.of(rows.getString("audio_path")),
                        rows.getTimestamp(
                                "started_at", utc
                        ).toInstant()
                ));
            }

            return recordings;

        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not retrieve recordings", e
            );
        }
    }
}
