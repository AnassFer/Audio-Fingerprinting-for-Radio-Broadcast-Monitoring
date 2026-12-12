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

        List<DailyPlayCount> reports = getDailyPlayCounts();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {

            writer.write("item_id,play_date,play_count");
            writer.newLine();

            for (DailyPlayCount report : reports) {

                writer.write(
                        report.itemId() + "," +
                                report.playDate() + "," +
                                report.playCount()
                );

                writer.newLine();
            }
        }
    }

    public void exportOwnerAirtime(Path file) throws IOException {

        List<OwnerAirtime> reports = getOwnerAirtime();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {

            writer.write("owner,total_airtime_ms");
            writer.newLine();

            for (OwnerAirtime report : reports) {

                writer.write(
                        escapeCsv(report.owner()) + "," +
                                report.totalAirtimeMs()
                );

                writer.newLine();
            }
        }
    }

    public void exportMissedAdverts(Path file) throws IOException {

        List<MissedAdvert> reports = getMissedAdverts();

        try (BufferedWriter writer = Files.newBufferedWriter(file)) {

            writer.write("schedule_id,item_id,title,owner,scheduled_at");
            writer.newLine();

            for (MissedAdvert report : reports) {

                writer.write(
                        report.scheduleId() + "," +
                                report.itemId() + "," +
                                escapeCsv(report.title()) + "," +
                                escapeCsv(report.owner()) + "," +
                                report.scheduledAt()
                );

                writer.newLine();
            }
        }
    }


    //================================
    //        HELPER
    //================================

    private String escapeCsv(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}