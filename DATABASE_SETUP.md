# Database Setup and Integration Guide

## 1. Prerequisites

- Java 21
- Maven
- MySQL Server 8.0+
- Docker Desktop (for integration tests)
- IntelliJ IDEA or another Java IDE

## 2. Database initialization

Open MySQL Workbench and execute:

```sql
CREATE DATABASE IF NOT EXISTS radio_monitor
CHARACTER SET utf8mb4;

CREATE USER IF NOT EXISTS 'radio_user'@'localhost'
IDENTIFIED BY 'your_password';

GRANT ALL PRIVILEGES ON radio_monitor.*
TO 'radio_user'@'localhost';
```

Replace `your_password` with your own password.

## 3. Environment variables

In IntelliJ, navigate to:

Run → Edit Configurations → Environment Variables

Configure the following:

| Variable | Value |
|---|---|
| DB_URL | jdbc:mysql://localhost:3306/radio_monitor |
| DB_USER | radio_user |
| DB_PASSWORD | Your database password |

Never commit database credentials.

## 4. Application startup

Initialize the database before constructing repositories.

```java
DataSource dataSource = DatabaseConfig.createDataSource();

DatabaseMigration.migrate(dataSource);
```

Flyway automatically executes pending migrations located in
`src/main/resources/db/migration/`.

| Migration | Purpose |
|---|---|
| V001 | Reference library and fingerprints |
| V002 | Recordings and detections |
| V003 | Reporting views |
| V004 | Advertisement schedules |
| V005 | Missed advertisements |

## 5. Repository initialization

```java
ReferenceRepository references =
        new JdbcReferenceRepository(dataSource);

FingerprintIndex fingerprintIndex =
        new JdbcFingerprintIndex(dataSource);

BroadcastRepository broadcasts =
        new JdbcBroadcastRepository(dataSource);

ReportDao reportDao =
        new JdbcReportDao(dataSource);

ReportService reportService =
        new ReportService(reportDao);
```

Inject these dependencies into the appropriate application services
using constructor injection.

## 6. Available methods

### ReferenceRepository

| Method | Purpose |
|---|---|
| findAll() | Retrieve all library items |
| findById(id) | Retrieve an item by ID |
| saveWithFingerprints(item, frames) | Save an item and its fingerprints atomically |

Example:

```java
List<ReferenceItem> items = references.findAll();
```

### FingerprintIndex

| Method | Purpose |
|---|---|
| lookup(values) | Find matching fingerprint locations |
| readBlock(itemId, firstFrame, count) | Retrieve consecutive fingerprints |

Example:

```java
List<IndexHit> hits = fingerprintIndex.lookup(Set.of(42));

int[] block = fingerprintIndex.readBlock(7L, 1L, 256);
```

Frame numbering starts at 1.

### BroadcastRepository

| Method | Purpose |
|---|---|
| saveRecording(recording) | Register a broadcast recording |
| saveDetection(detection) | Save a detected play |
| findDetections(recordingId) | Retrieve detections chronologically |
| findAllRecordings() | Retrieve recordings, newest first |

Example:

```java
List<Recording> recordings =
        broadcasts.findAllRecordings();

List<Detection> detections =
        broadcasts.findDetections(recordingId);
```

### ReportService

| Method | Purpose |
|---|---|
| getDailyPlayCounts() | Daily detection counts |
| getOwnerAirtime() | Total airtime per owner |
| getMissedAdverts() | Unmatched scheduled advertisements |
| importSchedule(path) | Import advertisement schedules |
| exportDailyPlayCounts(path) | Export play counts |
| exportOwnerAirtime(path) | Export airtime |
| exportMissedAdverts(path) | Export missed advertisements |

Example:

```java
List<DailyPlayCount> plays =
        reportService.getDailyPlayCounts();

List<OwnerAirtime> airtime =
        reportService.getOwnerAirtime();

List<MissedAdvert> missed =
        reportService.getMissedAdverts();
```

## 7. Schedule CSV format

```csv
item_id,scheduled_at
7,2026-12-12T08:00:00Z
7,2026-12-12T12:00:00Z
9,2026-12-12T18:00:00Z
```

Scheduled items must exist in the reference library.

## 8. Integration conventions

- Store timestamps in UTC.
- Express durations and detection offsets in milliseconds.
- Frame indexes start at 1.
- Reference and recording IDs are supplied by the application.
- Content types are SONG, ADVERT and JINGLE.
- Execute database operations in JavaFX background tasks.
- Handle database exceptions in the application layer.
- Execute migrations before accessing repositories.
- Use new numbered migrations for future schema changes.

## 9. Testing

Start Docker Desktop and execute:

```bash
mvn test
```

Integration tests use a temporary MySQL instance through Testcontainers.
The application uses the permanent database configured through
environment variables.

## 10. Known limitations

- Missed advertisement reporting currently uses a five-second tolerance.
- Schedule reconciliation still requires handling overlapping slots,
  future schedules and recording coverage.
- The current schedule importer expects a simple two-column CSV.