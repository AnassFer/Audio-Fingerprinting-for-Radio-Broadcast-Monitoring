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

    @Test
    void exportsReportsWithSemicolonDelimiter() throws IOException {
        var delimiter = ReportService.CsvDelimiter.SEMICOLON;
        var date = LocalDate.of(2026, 12, 10);
        var scheduledAt = Instant.parse("2026-12-10T12:00:00Z");
        String owner = "Coffee; \"Premium\"";
        when(reportDao.findDailyPlayCounts()).thenReturn(List.of(new DailyPlayCount(7, date, 5)));
        when(reportDao.findOwnerAirtime()).thenReturn(List.of(new OwnerAirtime(owner, 30000)));
        when(reportDao.findMissedAdverts()).thenReturn(List.of(
                new MissedAdvert(1, 7, "Coffee, today", owner, scheduledAt)));

        Path plays = directory.resolve("plays-semicolon.csv");
        Path airtime = directory.resolve("airtime-semicolon.csv");
        Path missed = directory.resolve("missed-semicolon.csv");
        service.exportDailyPlayCounts(plays, delimiter);
        service.exportOwnerAirtime(airtime, delimiter);
        service.exportMissedAdverts(missed, delimiter);

        assertEquals(List.of("item_id;play_date;play_count", "7;2026-12-10;5"), Files.readAllLines(plays));
        assertEquals(List.of("owner;total_airtime_ms", "\"Coffee; \"\"Premium\"\"\";30000"),
                Files.readAllLines(airtime));
        assertEquals(List.of("schedule_id;item_id;title;owner;scheduled_at",
                "1;7;\"Coffee, today\";\"Coffee; \"\"Premium\"\"\";2026-12-10T12:00:00Z"), Files.readAllLines(missed));
    }
}
