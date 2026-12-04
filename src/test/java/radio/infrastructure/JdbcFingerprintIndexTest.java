package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import radio.model.monitoring.IndexHit;
import radio.model.domain.ContentType;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.ReferenceItem;
import radio.model.domain.Detection;
import radio.model.domain.Recording;

import java.nio.file.Path;
import java.time.Instant;

import java.util.Collections;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
class JdbcFingerprintIndexTest {

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("radio_test")
            .withInitScripts(
                    "db/migration/V001__create_reference_library.sql",
                    "db/migration/V002__create_recordings_and_detections.sql");

    static JdbcFingerprintIndex index;
    static JdbcReferenceRepository references;
    static JdbcBroadcastRepository broadcasts;

    @BeforeAll
    static void setUp() throws Exception {
        MysqlDataSource dataSource = new MysqlDataSource();
        dataSource.setURL(mysql.getJdbcUrl());
        dataSource.setUser(mysql.getUsername());
        dataSource.setPassword(mysql.getPassword());

        index = new JdbcFingerprintIndex(dataSource);
        references = new JdbcReferenceRepository(dataSource);
        broadcasts = new JdbcBroadcastRepository(dataSource);

        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                    INSERT INTO reference_items (id, type, title, owner, duration_ms)
                    VALUES
                        (7, 'ADVERT', 'Advert A', 'Owner A', 30),
                        (9, 'ADVERT', 'Advert B', 'Owner B', 20)
                    """);

            statement.executeUpdate("""
                    INSERT INTO sub_fingerprints (item_id, frame_index, fingerprint)
                    VALUES
                        (7, 1, 42),
                        (7, 2, 91),
                        (7, 3, 18),
                        (9, 1, 42),
                        (9, 2, 4294967295)
                    """);
        }
    }

    @Test
    void lookupFindsBothAdvertsContaining42() {
        List<IndexHit> hits = index.lookup(Set.of(42));

        assertEquals(2, hits.size());
        assertEquals(
                Set.of(new IndexHit(42, 7L, 1L), new IndexHit(42, 9L, 1L)),
                Set.copyOf(hits)
        );
    }

    @Test
    void readBlockStartsAtRequestedFrameAndStopsAtEndOfAdvert() {
        // Advert 7 contains [42, 91, 18]. Only two frames remain from frame 2.
        int[] result = index.readBlock(7L, 2L, 5);

        assertArrayEquals(new int[]{91, 18}, result);
    }

    @Test
    void readBlockReturnsOnlyTheRequestedNumberOfFrames() {
        assertArrayEquals(new int[]{42, 91}, index.readBlock(7L, 1L, 2));
    }

    @Test
    void lookupAndReadBlockPreserveAll32Bits() {
        // MySQL stores 4294967295. Java represents those same 32 bits as -1.
        assertEquals(List.of(new IndexHit(-1, 9L, 2L)), index.lookup(Set.of(-1)));
        assertArrayEquals(new int[]{-1}, index.readBlock(9L, 2L, 1));
    }


    // Testing references against fingerprint indexing

    // HELPER: Creates random sequence of 32 bits
    private static FingerprintFrame frame(long index, int bits) {
        return new FingerprintFrame(index, bits, Collections.nCopies(32, 1.0));
    }

    @Test
    void savesAdvertAndReadsBackItsFingerprints() {
        ReferenceItem advert = new ReferenceItem(
                12L, "Campus Radio Advert", ContentType.ADVERT, "Campus Radio", 30_000L
        );

        references.saveWithFingerprints(advert, List.of(
                frame(1, 42),
                frame(2, -1),
                frame(3, 18)
        ));

        assertEquals(advert, references.findById(12L).orElseThrow());
        assertArrayEquals(new int[]{42, -1, 18}, index.readBlock(12L, 1L, 3));
    }

    @Test
    void rollsBackAdvertWhenTwoFramesHaveTheSameIndex() {
        ReferenceItem advert = new ReferenceItem(
                13L, "Duplicate Frame Test", ContentType.ADVERT, "Campus Radio", 10_000L
        );

        // The primary key (item_id, frame_index) makes the second frame fail.
        assertThrows(IllegalStateException.class, () ->
                references.saveWithFingerprints(advert, List.of(
                        frame(1, 42),
                        frame(1, 91)
                ))
        );

        assertTrue(references.findById(13L).isEmpty());
        assertArrayEquals(new int[0], index.readBlock(13L, 1L, 2));
    }

    @Test
    void storesTwoPlaysOfTheSameAdvertInOneRecording() throws Exception {
        try (Connection connection = mysql.createConnection("");
             Statement statement = connection.createStatement()) {

            statement.executeUpdate("""
                INSERT INTO recordings (id, audio_path, started_at)
                VALUES (101, 'morning-radio.wav', '2026-12-04 08:00:00')
                """);

            statement.executeUpdate("""
                INSERT INTO detections
                    (recording_id, item_id, start_ms, end_ms, confidence)
                VALUES
                    (101, 7, 70000, 100000, 0.96),
                    (101, 7, 10000,  40000, 0.98)
                """);

            try (var rows = statement.executeQuery("""
                SELECT start_ms, end_ms
                FROM detections
                WHERE recording_id = 101 AND item_id = 7
                ORDER BY start_ms
                """)) {
                assertTrue(rows.next());
                assertEquals(10_000L, rows.getLong("start_ms"));
                assertEquals(40_000L, rows.getLong("end_ms"));

                assertTrue(rows.next());
                assertEquals(70_000L, rows.getLong("start_ms"));
                assertEquals(100_000L, rows.getLong("end_ms"));

                assertFalse(rows.next());
            }
        }
    }

    @Test
    void readsOnlyTheRequestedRecordingsDetectionsInTimelineOrder() {
        Recording morning = new Recording(
                201L, Path.of("morning.wav"), Instant.parse("2026-12-04T08:00:00Z")
        );
        Recording evening = new Recording(
                202L, Path.of("evening.wav"), Instant.parse("2026-12-04T18:00:00Z")
        );

        broadcasts.saveRecording(morning);
        broadcasts.saveRecording(evening);
        assertEquals(List.of(), broadcasts.findDetections(morning.id()));

        Detection firstPlay = new Detection(morning.id(), 7L, 10_000L, 40_000L, 0.98);
        Detection secondPlay = new Detection(morning.id(), 7L, 70_000L, 100_000L, 0.96);
        Detection eveningPlay = new Detection(evening.id(), 7L, 5_000L, 35_000L, 0.95);

        broadcasts.saveDetection(secondPlay);
        broadcasts.saveDetection(eveningPlay);
        broadcasts.saveDetection(firstPlay);

        assertEquals(List.of(firstPlay, secondPlay), broadcasts.findDetections(morning.id()));
        assertEquals(List.of(eveningPlay), broadcasts.findDetections(evening.id()));
    }

}