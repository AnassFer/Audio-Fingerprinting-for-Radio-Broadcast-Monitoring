package radio.model.features;

import radio.model.domain.DailyPlayCount;
import radio.model.domain.MissedAdvert;
import radio.model.domain.OwnerAirtime;
import radio.model.domain.ScheduledAdvert;
import radio.persistence.ReportDao;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

public class ReportService {

    private final ReportDao reportDao;

    public ReportService(ReportDao reportDao) {
        this.reportDao = reportDao;
    }

    public int importSchedule(Path file) throws IOException {

        List<ScheduledAdvert> schedule = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(file)) {

            String header = reader.readLine();

            if (!"item_id,scheduled_at".equals(header)) {
                throw new IllegalArgumentException(
                        "Invalid CSV header"
                );
            }

            String line;
            int lineNumber = 1;

            while ((line = reader.readLine()) != null) {

                lineNumber++;

                if (line.isBlank()) {
                    continue;
                }

                String[] columns = line.split(",", -1);

                if (columns.length != 2) {
                    throw new IllegalArgumentException(
                            "Invalid format at line " + lineNumber
                    );
                }

                try {
                    long itemId = Long.parseLong(columns[0].trim());

                    Instant scheduledAt =
                            Instant.parse(columns[1].trim());

                    schedule.add(
                            new ScheduledAdvert(itemId, scheduledAt)
                    );

                } catch (NumberFormatException |
                         DateTimeParseException e) {

                    throw new IllegalArgumentException(
                            "Invalid data at line " + lineNumber, e
                    );
                }
            }
        }

        if (schedule.isEmpty()) {
            throw new IllegalArgumentException(
                    "The schedule contains no advertisements"
            );
        }

        reportDao.saveSchedule(schedule);

        return schedule.size();
    }

    public List<MissedAdvert> getMissedAdverts() {
        return reportDao.findMissedAdverts();
    }

    public List<DailyPlayCount> getDailyPlayCounts() {
        return reportDao.findDailyPlayCounts();
    }

    public List<OwnerAirtime> getOwnerAirtime() {
        return reportDao.findOwnerAirtime();
    }

    public void exportDailyPlayCounts(Path file) throws IOException {
        exportDailyPlayCounts(file, CsvDelimiter.COMMA);
    }

    public void exportDailyPlayCounts(Path file, CsvDelimiter delimiter) throws IOException {
        List<DailyPlayCount> reports = getDailyPlayCounts();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            writeRow(writer, delimiter, "item_id", "play_date", "play_count");
            for (DailyPlayCount report : reports) {
                writeRow(writer, delimiter, Long.toString(report.itemId()),
                        report.playDate().toString(), Long.toString(report.playCount()));
            }
        }
    }

    public void exportOwnerAirtime(Path file) throws IOException {
        exportOwnerAirtime(file, CsvDelimiter.COMMA);
    }

    public void exportOwnerAirtime(Path file, CsvDelimiter delimiter) throws IOException {
        List<OwnerAirtime> reports = getOwnerAirtime();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            writeRow(writer, delimiter, "owner", "total_airtime_ms");
            for (OwnerAirtime report : reports) {
                writeRow(writer, delimiter, escapeCsv(report.owner()), Long.toString(report.totalAirtimeMs()));
            }
        }
    }

    public void exportMissedAdverts(Path file) throws IOException {
        exportMissedAdverts(file, CsvDelimiter.COMMA);
    }

    public void exportMissedAdverts(Path file, CsvDelimiter delimiter) throws IOException {
        List<MissedAdvert> reports = getMissedAdverts();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {
            writeRow(writer, delimiter, "schedule_id", "item_id", "title", "owner", "scheduled_at");
            for (MissedAdvert report : reports) {
                writeRow(writer, delimiter, Long.toString(report.scheduleId()), Long.toString(report.itemId()),
                        escapeCsv(report.title()), escapeCsv(report.owner()), report.scheduledAt().toString());
            }
        }
    }

    private void writeRow(BufferedWriter writer, CsvDelimiter delimiter, String... fields) throws IOException {
        writer.write(String.join(delimiter.separator, fields));
        writer.newLine();
    }

    private String escapeCsv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    public enum CsvDelimiter {
        COMMA(","),
        SEMICOLON(";");

        private final String separator;

        CsvDelimiter(String separator) {
            this.separator = separator;
        }
    }
}
