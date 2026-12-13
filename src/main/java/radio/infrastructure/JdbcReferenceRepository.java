package radio.infrastructure;

import radio.model.domain.ContentType;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.ReferenceItem;
import radio.persistence.ReferenceRepository;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class JdbcReferenceRepository implements ReferenceRepository {
    private static final int BATCH_SIZE = 1_000;

    private final DataSource dataSource;

    public JdbcReferenceRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void saveWithFingerprints(ReferenceItem item, Iterable<FingerprintFrame> frames) {
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);

            try {
                insertItem(connection, item);
                insertFrames(connection, item.id(), frames);
                connection.commit();
                JdbcFingerprintIndex.libraryChanged();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not save reference item " + item.id(), e);
        }
    }

    @Override
    public Optional<ReferenceItem> findById(long id) {
        String sql = """
                SELECT id, title, type, owner, duration_ms
                FROM reference_items
                WHERE id = ?
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);

            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }

                return Optional.of(new ReferenceItem(
                        rows.getLong("id"),
                        rows.getString("title"),
                        ContentType.valueOf(rows.getString("type")),
                        rows.getString("owner"),
                        rows.getLong("duration_ms")
                ));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read reference item " + id, e);
        }
    }

    @Override
    public List<ReferenceItem> findAll() {

        String sql = """
            SELECT id, title, type, owner, duration_ms
            FROM reference_items
            ORDER BY title, id
            """;

        List<ReferenceItem> items = new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement =
                     connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {

            while (rows.next()) {

                items.add(new ReferenceItem(
                        rows.getLong("id"),
                        rows.getString("title"),
                        ContentType.valueOf(rows.getString("type")),
                        rows.getString("owner"),
                        rows.getLong("duration_ms")
                ));
            }

            return items;

        } catch (SQLException e) {
            throw new IllegalStateException(
                    "Could not retrieve reference items", e
            );
        }
    }

    //==========================================
    //                HELPER
    //==========================================

    private void insertItem(Connection connection, ReferenceItem item) throws SQLException {
        String sql = """
                INSERT INTO reference_items (id, title, type, owner, duration_ms)
                VALUES (?, ?, ?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, item.id());
            statement.setString(2, item.title());
            statement.setString(3, item.type().name());
            statement.setString(4, item.owner());
            statement.setLong(5, item.durationMs());
            statement.executeUpdate();
        }
    }

    private void insertFrames(Connection connection, long itemId,
                              Iterable<FingerprintFrame> frames) throws SQLException {
        String sql = """
                INSERT INTO sub_fingerprints (item_id, frame_index, fingerprint)
                VALUES (?, ?, ?)
                """;

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int pending = 0;

            for (FingerprintFrame frame : frames) {
                statement.setLong(1, itemId);
                statement.setLong(2, frame.frameIndex());
                statement.setLong(3, Integer.toUnsignedLong(frame.bits()));
                statement.addBatch();
                pending++;

                if (pending == BATCH_SIZE) {
                    statement.executeBatch();
                    pending = 0;
                }
            }

            if (pending > 0) {
                statement.executeBatch();
            }
        }
    }
}