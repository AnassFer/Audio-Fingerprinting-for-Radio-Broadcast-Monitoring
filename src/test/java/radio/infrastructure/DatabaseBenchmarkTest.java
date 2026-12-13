package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import radio.model.domain.ContentType;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.ReferenceItem;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
class DatabaseBenchmarkTest {

    private static final int FRAME_COUNT = 1_000_000;

    @Container
    static final MySQLContainer<?> mysql =
            new MySQLContainer<>("mysql:8.0")
                    .withDatabaseName("radio_benchmark");

    private static MysqlDataSource dataSource;
    private static JdbcReferenceRepository references;
    private static JdbcFingerprintIndex index;

    @BeforeAll
    static void setUp() throws Exception {

        dataSource = new MysqlDataSource();

        dataSource.setURL(mysql.getJdbcUrl());
        dataSource.setUser(mysql.getUsername());
        dataSource.setPassword(mysql.getPassword());

        dataSource.setSessionVariables("time_zone='+00:00'");
        dataSource.setRewriteBatchedStatements(true);

        DatabaseMigration.migrate(dataSource);

        references = new JdbcReferenceRepository(dataSource);
        index = new JdbcFingerprintIndex(dataSource);
    }

    @Test
    void benchmarkDatabasePerformance() throws Exception {

        ReferenceItem item = new ReferenceItem(
                1001L,
                "Benchmark Song",
                ContentType.SONG,
                "Benchmark Owner",
                12_000_000L
        );

        List<Double> reliability =
                Collections.nCopies(32, 1.0);

        Iterable<FingerprintFrame> frames = () ->
                IntStream.rangeClosed(1, FRAME_COUNT)
                        .mapToObj(i -> new FingerprintFrame(
                                i,
                                fingerprintFor(i),
                                reliability
                        ))
                        .iterator();

        // Benchmark insertion
        long start = System.nanoTime();

        references.saveWithFingerprints(item, frames);

        long end = System.nanoTime();

        double seconds = (end - start) / 1_000_000_000.0;

        System.out.println("===== INSERTION =====");

        System.out.printf(
                "Insertion time: %.3f seconds%n",
                seconds
        );

        System.out.printf(
                "Throughput: %.2f fingerprints/second%n",
                FRAME_COUNT / seconds
        );

        // Verify that all fingerprints were inserted
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("""
                     SELECT COUNT(*)
                     FROM sub_fingerprint
                     WHERE item_id = 1001
                     """)) {

            assertTrue(rows.next());
            assertEquals(FRAME_COUNT, rows.getLong(1));
        }

        // Benchmark lookup
        int target = fingerprintFor(500_000);

        start = System.nanoTime();

        var hits = index.lookup(Set.of(target));

        end = System.nanoTime();

        assertEquals(1, hits.size());
        assertEquals(500_000L, hits.getFirst().referenceFrameIndex());

        System.out.println("===== LOOKUP =====");

        System.out.printf(
                "Lookup time: %.3f ms%n",
                (end - start) / 1_000_000.0
        );

        // Benchmark block retrieval
        start = System.nanoTime();

        int[] block = index.readBlock(1001L, 500_000L, 256);

        end = System.nanoTime();

        assertEquals(256, block.length);
        assertEquals(target, block[0]);

        System.out.println("===== BLOCK RETRIEVAL =====");

        System.out.printf(
                "Block retrieval time: %.3f ms%n",
                (end - start) / 1_000_000.0
        );

        // Analyze SQL execution plans
        explain("""
                SELECT fingerprint, item_id, frame_index
                FROM sub_fingerprint
                WHERE fingerprint = %d
                """.formatted(Integer.toUnsignedLong(target)));

        explain("""
                SELECT fingerprint
                FROM sub_fingerprint
                WHERE item_id = 1001
                AND frame_index >= 500000
                ORDER BY frame_index
                LIMIT 256
                """);
    }

    private static int fingerprintFor(int frameIndex) {
        return frameIndex * 0x9E3779B9;
    }

    private void explain(String sql) throws Exception {

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows =
                     statement.executeQuery("EXPLAIN ANALYZE " + sql)) {

            System.out.println("===== EXECUTION PLAN =====");

            while (rows.next()) {
                System.out.println(rows.getString(1));
            }
        }
    }
}