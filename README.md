# Audio Fingerprinting for Radio Broadcast Monitoring

This JavaFX desktop app identifies known songs, adverts, and jingles in radio broadcasts by matching audio fingerprints against a reference library. The timeline shows when each match aired, and reports summarize play counts and airtime.

## Requirements

- JDK 21 and Apache Maven to run the app
- MySQL Server 8.0+ to save reference clips and scan your own broadcasts
- Docker to run the database integration tests

## Setup

Run this command from the repository root to open the built-in sample broadcast.

```sh
mvn javafx:run
```

The sample opens without MySQL. To scan your own audio, create the database and user using the [database setup guide](DATABASE_SETUP.md#2-database-initialization). Then set the connection details and launch the app from the same PowerShell session, replacing the password placeholder with your own.

```powershell
$env:DB_URL = 'jdbc:mysql://localhost:3306/radio_monitor'
$env:DB_USER = 'radio_user'
$env:DB_PASSWORD = '<your database password>'
mvn "-Djavafx.args=--database" javafx:run
```

Import a known WAV clip in **Reference Library**, then scan a broadcast WAV in **Streaming Monitor** to see where the clip appears.
