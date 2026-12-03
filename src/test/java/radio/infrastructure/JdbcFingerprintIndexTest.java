package radio.infrastructure;

import com.mysql.cj.jdbc.MysqlDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import radio.model.monitoring.IndexHit;
import radio.model.domain.ContentType;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.ReferenceItem;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

@Testcontainers
class JdbcFingerprintIndexTest {

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0")
            .withDatabaseName("radio_test")
            .withInitScript("db/migration/V001__create_reference_library.sql");

    static JdbcFingerprintIndex index;
    static JdbcReferenceRepository references;

    @BeforeAll
    static void setUp() throws Exception {
        MysqlDataSource dataSource = new MysqlDataSource();
        dataSource.setURL(mysql.getJdbcUrl());
        dataSource.setUser(mysql.getUsername());
        dataSource.setPassword(mysql.getPassword());

        index = new JdbcFingerprintIndex(dataSource);
        references = new JdbcReferenceRepository(dataSource);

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


}