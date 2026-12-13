package radio.infrastructure;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;

import radio.model.monitoring.IndexHit;
import radio.persistence.FingerprintIndex;

public class JdbcFingerprintIndex implements FingerprintIndex {
    // One rolling window per index. A common fingerprint can have many hits.
    private static final int MAX_VALUES = 2_048;
    private static final int MAX_HITS = 8_192;
    private static final long MAX_AGE = TimeUnit.SECONDS.toNanos(1);
    private static final Comparator<IndexHit> HIT_ORDER = Comparator
            .comparingLong(IndexHit::itemId).thenComparingLong(IndexHit::referenceFrameIndex);
    private static final AtomicLong LIBRARY_VERSION = new AtomicLong();

    private final DataSource dataSource;
    private volatile Window previous;

    private record Window(long version, long started, Set<Integer> values, List<IndexHit> hits) {}

    static void libraryChanged() {
        LIBRARY_VERSION.incrementAndGet();
    }

    public JdbcFingerprintIndex(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public List<IndexHit> lookup(Set<Integer> values) {
        if (values.isEmpty()) {
            return List.of();
        }

        if (values.size() > MAX_VALUES) {
            return query(values);
        }

        long version = LIBRARY_VERSION.get();
        long now = System.nanoTime();
        Window cached = previous;
        List<IndexHit> hits;
        long started = now;
        if (cached == null || cached.version() != version || now - cached.started() >= MAX_AGE) {
            hits = query(values);
        } else {
            // Carry the original expiry forward, even when every lookup overlaps.
            started = cached.started();
            Set<Integer> missing = new HashSet<>(values);
            missing.removeAll(cached.values());
            hits = new ArrayList<>();
            for (IndexHit hit : cached.hits()) {
                if (values.contains(hit.bits())) {
                    hits.add(hit);
                }
            }
            if (!missing.isEmpty()) {
                hits.addAll(query(missing));
                hits.sort(HIT_ORDER);
            }
        }

        // Store misses too, and never retain the matcher's mutable keySet view.
        previous = hits.size() <= MAX_HITS
                ? new Window(version, started, Set.copyOf(values), List.copyOf(hits))
                : null;
        return hits;
    }

    private List<IndexHit> query(Set<Integer> values) {
        String placeholders = String.join(", ", Collections.nCopies(values.size(), "?"));
        String sql = """
                SELECT fingerprint, item_id, frame_index
                FROM sub_fingerprints
                WHERE fingerprint IN (%s)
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
                            (int) rows.getLong("fingerprint"),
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
    public List<int[]> readBlocks(List<BlockRequest> requests, int count) {
        // Bound the SQL size and result buffers. Single reads keep the simpler query.
        if (requests.size() < 2 || requests.size() > 32 || count <= 0 || count > 4096) {
            return FingerprintIndex.super.readBlocks(requests, count);
        }

        // Each branch has its own LIMIT, even for overlapping ranges or gaps in frame indices.
        StringJoiner sql = new StringJoiner(" UNION ALL ", "", " ORDER BY slot, frame_index");
        for (int slot = 0; slot < requests.size(); slot++) {
            sql.add("""
                    (SELECT %d AS slot, frame_index, fingerprint
                     FROM sub_fingerprints
                     WHERE item_id = ? AND frame_index >= ?
                     ORDER BY frame_index LIMIT ?)
                    """.formatted(slot));
        }

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql.toString())) {
            int parameter = 1;
            for (BlockRequest request : requests) {
                statement.setLong(parameter++, request.itemId());
                statement.setLong(parameter++, request.firstFrame());
                statement.setInt(parameter++, count);
            }

            List<int[]> blocks = new ArrayList<>(requests.size());
            try (ResultSet rows = statement.executeQuery()) {
                boolean available = rows.next();
                for (int slot = 0; slot < requests.size(); slot++) {
                    int[] words = new int[count];
                    int size = 0;
                    while (available && rows.getInt(1) == slot) {
                        words[size++] = (int) rows.getLong(3);
                        available = rows.next();
                    }
                    blocks.add(size == count ? words : Arrays.copyOf(words, size));
                }
            }
            return blocks;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read fingerprint blocks", e);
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
                SELECT fingerprint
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
            values[size++] = (int) rows.getLong("fingerprint");
        }
        return Arrays.copyOf(values, size);
    }
}