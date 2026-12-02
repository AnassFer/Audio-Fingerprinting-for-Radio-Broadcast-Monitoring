package radio.infrastructure;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;

import radio.model.monitoring.IndexHit;
import radio.persistence.FingerprintIndex;

public class JdbcFingerprintIndex implements FingerprintIndex {
    private final DataSource dataSource;

    public JdbcFingerprintIndex(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<IndexHit> lookup(Set<Integer> values) {
        if (values.isEmpty()) {
            return List.of();
        }

        String placeholders = String.join(", ", Collections.nCopies(values.size(), "?"));
        String sql = """
                SELECT fingerprint_value, item_id, frame_index
                FROM sub_fingerprints
                WHERE fingerprint_value IN (%s)
                ORDER BY item_id, frame_index
                """.formatted(placeholders);

        List<IndexHit> hits = new ArrayList<>();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            int parameter = 1;
            for (int value : values) {
                statement.setLong(parameter++, Integer.toUnsignedLong(value));
            }

            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) {
                    hits.add(new IndexHit(
                            (int) rows.getLong("fingerprint_value"),
                            rows.getLong("item_id"),
                            rows.getLong("frame_index")
                    ));
                }
            }
            return hits;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not look up fingerprints", e);
        }
    }

    @Override
    public int[] readBlock(long itemId, long firstFrame, int count) {
        if (firstFrame < 1 || count < 0) {
            throw new IllegalArgumentException("firstFrame must be >= 1 and count >= 0");
        }
        if (count == 0) {
            return new int[0];
        }

        String sql = """
                SELECT fingerprint_value
                FROM sub_fingerprints
                WHERE item_id = ? AND frame_index >= ?
                ORDER BY frame_index
                LIMIT ?
                """;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {

            statement.setLong(1, itemId);
            statement.setLong(2, firstFrame);
            statement.setInt(3, count);

            try (ResultSet rows = statement.executeQuery()) {
                return readValues(rows);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read block for item " + itemId, e);
        }
    }


    //========================================================
    //             HELPER
    //========================================================
    private static int[] readValues(ResultSet rows) throws SQLException {
        int[] values = new int[16];
        int size = 0;
        while (rows.next()) {
            if (size == values.length) {
                values = Arrays.copyOf(values, size * 2);
            }
            values[size++] = (int) rows.getLong("fingerprint_value");
        }
        return Arrays.copyOf(values, size);
    }
}