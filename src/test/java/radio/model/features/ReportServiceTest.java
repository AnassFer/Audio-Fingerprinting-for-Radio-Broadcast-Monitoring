package radio.model.features;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import radio.model.domain.DailyPlayCount;
import radio.model.domain.OwnerAirtime;
import radio.model.domain.MissedAdvert;
import radio.persistence.ReportDao;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReportServiceTest {

    private final ReportDao reportDao = mock(ReportDao.class);
    private final ReportService service = new ReportService(reportDao);

    @TempDir
    Path directory;

    @Test
    void exportsDailyPlayCounts() throws IOException {

        when(reportDao.findDailyPlayCounts()).thenReturn(
                List.of(
                        new DailyPlayCount(
                                7L,
                                LocalDate.of(2026, 12, 10),
                                5L
                        )
                )
        );

        Path file = directory.resolve("plays.csv");

        service.exportDailyPlayCounts(file);

        List<String> lines = Files.readAllLines(file);

        assertEquals(2, lines.size());
        assertEquals("item_id,play_date,play_count", lines.get(0));
        assertEquals("7,2026-12-10,5", lines.get(1));
    }

    @Test
    void exportsOwnerAirtime() throws IOException {

        when(reportDao.findOwnerAirtime()).thenReturn(
                List.of(
                        new OwnerAirtime("Coca-Cola", 180000L)
                )
        );

        Path file = directory.resolve("airtime.csv");

        service.exportOwnerAirtime(file);

        List<String> lines = Files.readAllLines(file);

        assertEquals("owner,total_airtime_ms", lines.get(0));
        assertEquals("\"Coca-Cola\",180000", lines.get(1));
    }

    @Test
    void exportsMissedAdverts() throws IOException {

        when(reportDao.findMissedAdverts()).thenReturn(
                List.of(
                        new MissedAdvert(
                                1L,
                                7L,
                                "Coffee Advert",
                                "Starbucks",
                                Instant.parse("2026-12-10T12:00:00Z")
                        )
                )
        );

        Path file = directory.resolve("missed.csv");

        service.exportMissedAdverts(file);

        List<String> lines = Files.readAllLines(file);

        assertEquals(2, lines.size());

        assertEquals(
                "1,7,\"Coffee Advert\",\"Starbucks\",2026-12-10T12:00:00Z",
                lines.get(1)
        );
    }

    @Test
    void escapesCommasAndQuotes() throws IOException {

        when(reportDao.findOwnerAirtime()).thenReturn(
                List.of(
                        new OwnerAirtime("Coffee, \"Premium\"", 30000L)
                )
        );

        Path file = directory.resolve("escaped.csv");

        service.exportOwnerAirtime(file);

        List<String> lines = Files.readAllLines(file);

        assertEquals(
                "\"Coffee, \"\"Premium\"\"\",30000",
                lines.get(1)
        );
    }

    @Test
    void exportsOnlyHeaderWhenReportIsEmpty() throws IOException {

        when(reportDao.findDailyPlayCounts()).thenReturn(List.of());

        Path file = directory.resolve("empty.csv");

        service.exportDailyPlayCounts(file);

        List<String> lines = Files.readAllLines(file);

        assertEquals(1, lines.size());
        assertEquals("item_id,play_date,play_count", lines.get(0));
    }
}