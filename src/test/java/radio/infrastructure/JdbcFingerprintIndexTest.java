package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import radio.model.domain.*;
import radio.model.features.ReportService;
import radio.model.monitoring.IndexHit;
import radio.persistence.FingerprintIndex.BlockRequest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;

import java.time.LocalDate;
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
            .withDatabaseName("radio_test");

    static JdbcFingerprintIndex index;
    static JdbcReferenceRepository references;
    static JdbcBroadcastRepository broadcasts;
    static JdbcReportDao reports;

    @BeforeAll
    static void setUp() throws Exception {
        MysqlDataSource dataSource = new MysqlDataSource();
        dataSource.setURL(mysql.getJdbcUrl());
        dataSource.setUser(mysql.getUsername());
        dataSource.setPassword(mysql.getPassword());

        DatabaseMigration.migrate(dataSource);

        index = new JdbcFingerprintIndex(dataSource);
        references = new JdbcReferenceRepository(dataSource);
        broadcasts = new JdbcBroadcastRepository(dataSource);
        reports = new JdbcReportDao(dataSource);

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
    void batchPreservesOrderDuplicatesMissingItemsAndShortBlocks() {
        var requests = List.of(
                new BlockRequest(9, 2),
                new BlockRequest(999999, 1),
                new BlockRequest(7, 1),
                new BlockRequest(7, 2),
                new BlockRequest(9, 2));
        List<int[]> blocks = index.readBlocks(requests, 2);
        assertEquals(requests.size(), blocks.size());
        assertArrayEquals(new int[]{-1}, blocks.get(0));
        assertArrayEquals(new int[0], blocks.get(1));
        assertArrayEquals(new int[]{42, 91}, blocks.get(2));
        assertArrayEquals(new int[]{91, 18}, blocks.get(3));
        assertArrayEquals(new int[]{-1}, blocks.get(4));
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
    void overlappingLookupsRefreshAfterImportAndKeepFrameOrder() {
        int first = 123456789;
        int second = Integer.MIN_VALUE;
        assertTrue(index.lookup(Set.of(first, second)).isEmpty());

        ReferenceItem item = new ReferenceItem(
                14L, "Cache test", ContentType.JINGLE, "Station", 48L);
        references.saveWithFingerprints(item, List.of(
                frame(1, first), frame(2, second), frame(3, first)));

        IndexHit start = new IndexHit(first, 14L, 1L);
        IndexHit middle = new IndexHit(second, 14L, 2L);
        IndexHit end = new IndexHit(first, 14L, 3L);
        assertEquals(List.of(middle), index.lookup(Set.of(second)));
        assertEquals(List.of(start, middle, end), index.lookup(Set.of(first, second)));
        assertEquals(List.of(start, end), index.lookup(Set.of(first)));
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


    @Test
    void reportsDailyPlaysAndOwnerAirtimeAcrossMidnight() throws Exception {
        try (Connection connection = mysql.createConnection("");
             Statement statement = connection.createStatement()) {

            statement.execute("SET SESSION time_zone = '+00:00'");

            statement.executeUpdate("""
                INSERT INTO reference_items
                    (id, title, type, owner, duration_ms)
                VALUES
                    (301, 'Report Test Advert', 'ADVERT',
                     'Report Test Owner', 30000)
                """);

            statement.executeUpdate("""
                INSERT INTO recordings (id, audio_path, started_at)
                VALUES
                    (301, 'report-test.wav', '2026-12-10 23:59:00')
                """);

            statement.executeUpdate("""
                INSERT INTO detections
                    (recording_id, item_id, start_ms, end_ms, confidence)
                VALUES
                    (301, 301, 10000, 40000, 0.98),
                    (301, 301, 70000, 100000, 0.97),
                    (301, 301, 130000, 160000, 0.96)
                """);

            assertEquals(
                    List.of(
                            new DailyPlayCount(301L, LocalDate.of(2026, 12, 10), 1L),
                            new DailyPlayCount(301L, LocalDate.of(2026, 12, 11), 2L)
                    ),
                    reports.findDailyPlayCounts().stream()
                            .filter(row -> row.itemId() == 301L)
                            .toList()
            );

            assertEquals(
                    List.of(new OwnerAirtime("Report Test Owner", 90_000L)),
                    reports.findOwnerAirtime().stream()
                            .filter(row -> row.owner().equals("Report Test Owner"))
                            .toList()
            );
        }
    }

    @Test
    void savesMultipleScheduledAdverts() throws Exception {

        List<ScheduledAdvert> schedule = List.of(
                new ScheduledAdvert(
                        7L,
                        Instant.parse("2026-12-12T08:00:00Z")
                ),
                new ScheduledAdvert(
                        7L,
                        Instant.parse("2026-12-12T12:00:00Z")
                ),
                new ScheduledAdvert(
                        7L,
                        Instant.parse("2026-12-12T18:00:00Z")
                )
        );

        reports.saveSchedule(schedule);

        try (Connection connection = mysql.createConnection("");
             Statement statement = connection.createStatement()) {

            statement.execute("SET SESSION time_zone = '+00:00'");

            try (var rows = statement.executeQuery("""
                SELECT scheduled_at
                FROM advert_schedule
                WHERE item_id = 7
                  AND scheduled_at >= '2026-12-12 08:00:00'
                  AND scheduled_at <= '2026-12-12 18:00:00'
                ORDER BY scheduled_at
                """)) {

                for (ScheduledAdvert advert : schedule) {
                    assertTrue(rows.next());

                    assertEquals(
                            advert.scheduledAt(),
                            rows.getTimestamp(
                                    "scheduled_at",
                                    java.util.Calendar.getInstance(
                                            java.util.TimeZone.getTimeZone("UTC")
                                    )
                            ).toInstant()
                    );
                }

                assertFalse(rows.next());
            }
        }
    }

    @Test
    void rejectsInvalidSchedule(@TempDir Path directory)
            throws Exception {

        ReportService service = new ReportService(reports);

        Path file = directory.resolve("invalid.csv");

        Files.writeString(file, """
            item_id,scheduled_at
            7,2026-12-16T08:00:00Z
            abc,invalid-date
            """);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.importSchedule(file)
        );
    }

    @Test
    void identifiesMissedAdvertisements() throws Exception {

        try (Connection connection = mysql.createConnection("");
             Statement statement = connection.createStatement()) {

            statement.execute("SET SESSION time_zone = '+00:00'");

            statement.executeUpdate("""
                INSERT INTO reference_items
                    (id, title, type, owner, duration_ms)
                VALUES
                    (501, 'Coffee Advert', 'ADVERT',
                     'Coffee Company', 30000)
                """);

            statement.executeUpdate("""
                INSERT INTO recordings
                    (id, audio_path, started_at)
                VALUES
                    (501, 'radio.wav', '2026-12-10 08:00:00')
                """);

            statement.executeUpdate("""
                INSERT INTO advert_schedule
                    (item_id, scheduled_at)
                VALUES
                    (501, '2026-12-10 08:00:00'),
                    (501, '2026-12-10 12:00:00'),
                    (501, '2026-12-10 18:00:00')
                """);

            statement.executeUpdate("""
                INSERT INTO detections
                    (recording_id, item_id,
                     start_ms, end_ms, confidence)
                VALUES
                    (501, 501, 2000, 32000, 0.98),
                    (501, 501, 36001000, 36031000, 0.97)
                """);

            ReportService service = new ReportService(reports);

            List<MissedAdvert> missed = service.getMissedAdverts()
                    .stream()
                    .filter(advert -> advert.itemId() == 501L)
                    .toList();

            assertEquals(1, missed.size());

            MissedAdvert advert = missed.getFirst();

            assertEquals("Coffee Advert", advert.title());

            assertEquals("Coffee Company", advert.owner());

            assertEquals(501L, advert.itemId());

            assertEquals(
                    Instant.parse("2026-12-10T12:00:00Z"),
                    advert.scheduledAt()
            );
        }
    }


    @Test
    void retrievesAllReferenceItems() {

        List<ReferenceItem> items = references.findAll();

        assertTrue(items.stream()
                .anyMatch(item -> item.id() == 7L));

        assertTrue(items.stream()
                .anyMatch(item -> item.id() == 9L));
    }

    @Test
    void retrievesRecordingsInDescendingOrder() {

        Recording first = new Recording(
                601L,
                Path.of("first.wav"),
                Instant.parse("2026-12-01T08:00:00Z")
        );

        Recording second = new Recording(
                602L,
                Path.of("second.wav"),
                Instant.parse("2026-12-02T08:00:00Z")
        );

        broadcasts.saveRecording(first);
        broadcasts.saveRecording(second);

        List<Recording> recordings =
                broadcasts.findAllRecordings()
                        .stream()
                        .filter(r -> r.id() == 601L || r.id() == 602L)
                        .toList();

        assertEquals(List.of(second, first), recordings);
    }

}