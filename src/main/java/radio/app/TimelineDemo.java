package radio.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import javafx.application.Application;
import javafx.concurrent.Task;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import radio.controller.EvaluationController;
import radio.controller.LibraryController;
import radio.controller.TimelineController;
import radio.infrastructure.DatabaseConfig;
import radio.infrastructure.DatabaseMigration;
import radio.infrastructure.JdbcBroadcastRepository;
import radio.infrastructure.JdbcFingerprintIndex;
import radio.infrastructure.JdbcReferenceRepository;
import radio.model.application.BroadcastScanService;
import radio.model.application.RadioMonitoringFacade;
import radio.model.application.ReferenceLibraryService;
import radio.model.audio.AudioSource;
import radio.model.audio.FingerprintExtractor;
import radio.model.audio.WavAudioSource;
import radio.model.domain.BerTrace;
import radio.model.domain.ContentType;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.domain.ReferenceItem;
import radio.model.features.EvaluationResult;
import radio.model.features.EvaluationService;
import radio.model.features.TestBroadcast;
import radio.model.features.TestBroadcast.ExpectedPlay;
import radio.model.features.TestBroadcastBuilder;
import radio.model.monitoring.MonitorListener;
import radio.model.monitoring.BroadcastMonitor;
import radio.model.monitoring.RecordingScanner;

public class TimelineDemo extends Application {
    private static final int SAMPLE_RATE = 8_000;
    private static final long SAMPLE_DURATION_MS = 18_000;
    private static final long JINGLE_ID = 42;
    private static final String DEMO_TITLE = "Demo station jingle";
    private static final String DEMO_OWNER = "Demo station";
    private static final List<DemoClip> SAMPLE_CLIPS = List.of(
            new DemoClip(11, "Opening mix", ContentType.SONG, 0, 1_800, 330),
            new DemoClip(JINGLE_ID, "Station jingle", ContentType.JINGLE, 2_000, 2_000, 440),
            new DemoClip(21, "Coffee spot", ContentType.ADVERT, 4_100, 1_700, 280),
            new DemoClip(JINGLE_ID, "Station jingle", ContentType.JINGLE, 6_000, 2_000, 440),
            new DemoClip(12, "Night drive", ContentType.SONG, 8_250, 5_300, 370),
            new DemoClip(22, "Weekend offer", ContentType.ADVERT, 13_900, 3_100, 310));
    private TimelineController timelineController;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) throws IOException {
        stage.setMinWidth(820);
        stage.setMinHeight(575);
        if (getParameters().getRaw().contains("--database")) {
            stage.setTitle("Audio Broadcast Monitor — MySQL demo");
            loadDatabaseWorkspace(stage);
        } else {
            stage.setTitle("Audio Broadcast Monitor — Sample broadcast");
            stage.setScene(new Scene(createWorkspace(null), 1080, 680));
        }
        stage.show();
    }

    private void loadDatabaseWorkspace(Stage stage) {
        var status = new Label("Connecting to MySQL...");
        status.setWrapText(true);
        status.getStyleClass().add("status-text");
        var startup = new VBox(status);
        startup.getStyleClass().addAll("monitor-workspace", "workspace");
        startup.getStylesheets().add(TimelineDemo.class.getResource("/radio/view/monitor.css").toExternalForm());
        var scene = new Scene(startup, 1080, 680);
        stage.setScene(scene);

        var setup = new Task<DatabaseDemo>() {
            @Override
            protected DatabaseDemo call() throws IOException {
                return openDatabaseDemo();
            }
        };
        setup.setOnSucceeded(event -> {
            try {
                scene.setRoot(createWorkspace(setup.getValue()));
            } catch (IOException error) {
                status.setText("Could not open the demo. " + error.getMessage());
            }
        });
        setup.setOnFailed(event -> status.setText("Could not start the MySQL demo. "
                + setup.getException().getMessage()));
        Thread.startVirtualThread(setup);
    }

    private static DatabaseDemo openDatabaseDemo() throws IOException {
        var dataSource = DatabaseConfig.createDataSource();
        DatabaseMigration.migrate(dataSource);
        var references = new JdbcReferenceRepository(dataSource);
        var extractor = new FingerprintExtractor();
        var library = new ReferenceLibraryService(extractor, references);
        var facade = new RadioMonitoringFacade(new BroadcastMonitor(extractor, new JdbcFingerprintIndex(dataSource)),
                recording -> new WavAudioSource(recording.audioPath()));
        var scans = new BroadcastScanService(facade, references, new JdbcBroadcastRepository(dataSource));

        Path folder = Files.createDirectories(Path.of("target", "demo"));
        Path jingle = folder.resolve("demo-reference.wav");
        Path broadcast = folder.resolve("demo-broadcast.wav");
        writeDemoReference(jingle);
        new TestBroadcastBuilder()
                .addClip(JINGLE_ID, jingle, 2_048)
                .addClip(JINGLE_ID, jingle, 16_000)
                .withBackgroundNoise(7, 0.005)
                .build(broadcast, 30_000);
        return new DatabaseDemo(library, scans, library.findAll(), jingle, broadcast);
    }

    private static void writeDemoReference(Path path) throws IOException {
        int frames = 10 * SAMPLE_RATE;
        int noteLength = SAMPLE_RATE / 2;
        int[] notes = {392, 523, 440, 587, 523, 659, 440, 349};
        var random = new Random(51);
        var samples = ByteBuffer.allocate(frames * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int index = 0; index < frames; index++) {
            int note = notes[index / noteLength % notes.length];
            int offset = index % noteLength;
            double envelope = Math.sin(Math.PI * offset / noteLength);
            double tone = Math.sin(2 * Math.PI * note * offset / SAMPLE_RATE);
            samples.putShort((short) (random.nextInt(-4_400, 4_401) + 2_500 * envelope * tone));
        }
        writeWav(path, samples.array(), frames);
    }

    @Override
    public void stop() {
        if (timelineController != null) {
            timelineController.stopPlayback();
        }
    }

    private Parent createWorkspace(DatabaseDemo database) throws IOException {
        TestBroadcast broadcast = createSampleBroadcast();
        var recording = new Recording(1, broadcast.audioPath(), Instant.EPOCH);
        List<ExpectedPlay> plays = broadcast.expectedPlays();
        List<ExpectedPlay> jingles = plays.stream().filter(play -> play.itemId() == JINGLE_ID).toList();
        Parent timeline = loadTimeline();
        Parent library = loadLibrary(database);
        Parent evaluation = loadEvaluation(createSampleFacade(List.of(jingles.getFirst())), recording, jingles);
        if (database == null) {
            timelineController.configureScan(createSampleFacade(plays), recording);
            var references = new HashMap<Long, ReferenceItem>();
            for (DemoClip clip : SAMPLE_CLIPS) {
                references.put(clip.itemId(), new ReferenceItem(clip.itemId(), clip.title(), clip.type(),
                        "Demo library", clip.durationMs()));
            }
            timelineController.configureTimeline(SAMPLE_DURATION_MS,
                    itemId -> Optional.ofNullable(references.get(itemId)), Optional.of(createSampleTrace(plays)));
        } else {
            timelineController.configureDatabaseScan(database.scans(), database.broadcast());
        }

        var workspace = new BorderPane(timeline);
        workspace.getStyleClass().add("monitor-workspace");
        workspace.getStylesheets().add(TimelineDemo.class.getResource("/radio/view/monitor.css").toExternalForm());

        var navigation = new ToggleGroup();
        var timelineButton = navigationButton("Streaming Monitor", "▣", "timelineNavigation", navigation);
        var libraryButton = navigationButton("Reference Library", "▥", "libraryNavigation", navigation);
        var evaluationButton = navigationButton("Evaluation Lab", "⚗", "evaluationNavigation", navigation);
        timelineButton.setSelected(true);
        timelineButton.setOnAction(event -> {
            timelineButton.setSelected(true);
            workspace.setCenter(timeline);
        });
        libraryButton.setOnAction(event -> {
            libraryButton.setSelected(true);
            workspace.setCenter(library);
        });
        evaluationButton.setOnAction(event -> {
            evaluationButton.setSelected(true);
            workspace.setCenter(evaluation);
        });

        var title = new Label("Broadcast Monitor");
        title.getStyleClass().add("app-title");
        var mode = new Label(database == null ? "Sample mode" : "MySQL demo");
        mode.getStyleClass().add("mode-label");
        var spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);
        var sidebar = new VBox(4, title, timelineButton,
                libraryButton, unavailableView("Repeat Discovery", "⟳"),
                evaluationButton, unavailableView("Reports", "▤"), spacer, mode);
        sidebar.getStyleClass().add("monitor-navigation");
        workspace.setLeft(sidebar);
        return workspace;
    }

    private static ToggleButton navigationButton(String text, String symbol, String id, ToggleGroup group) {
        var button = new ToggleButton(text);
        button.setId(id);
        button.setToggleGroup(group);
        button.setMaxWidth(Double.MAX_VALUE);
        button.getStyleClass().add("navigation-button");
        var icon = new Label(symbol);
        icon.getStyleClass().add("navigation-icon");
        button.setGraphic(icon);
        return button;
    }

    private static ToggleButton unavailableView(String text, String symbol) {
        ToggleButton button = navigationButton(text, symbol, null, null);
        button.setDisable(true);
        button.setTooltip(new Tooltip("This screen is not available in the sample demo."));
        return button;
    }

    private static BerTrace createSampleTrace(List<ExpectedPlay> plays) {
        int intervalMs = 40;
        List<BerTrace.Point> points = new ArrayList<>();
        for (long time = 0; time <= SAMPLE_DURATION_MS; time += intervalMs) {
            double error = 0.82 + 0.025 * Math.sin(time / 83.0) + 0.017 * Math.cos(time / 31.0);
            for (ExpectedPlay play : plays) {
                double inside = Math.min(time - play.startMs(), play.endMs() - time);
                error -= 0.69 * Math.clamp(inside / 180.0, 0, 1);
            }
            points.add(new BerTrace.Point(time, error));
        }
        return new BerTrace(points, intervalMs, 0.35);
    }

    private Parent loadTimeline() throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/timeline.fxml"));
        Parent timeline = loader.load();
        timelineController = loader.getController();
        return timeline;
    }

    private static Parent loadLibrary(DatabaseDemo database) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/library.fxml"));
        Parent library = loader.load();
        if (database != null) {
            LibraryController controller = loader.getController();
            controller.setImporter(database.library()::importWav);
            controller.showSavedReferences(database.references());
            boolean alreadyImported = database.references().stream().anyMatch(item ->
                    DEMO_TITLE.equals(item.title()) && DEMO_OWNER.equals(item.owner()) && item.type() == ContentType.JINGLE);
            if (!alreadyImported) {
                controller.prefill(database.jingle(), DEMO_TITLE, ContentType.JINGLE, DEMO_OWNER);
            }
        }
        return library;
    }

    private static Parent loadEvaluation(RadioMonitoringFacade facade, Recording recording, List<ExpectedPlay> expected)
            throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/evaluation.fxml"));
        Parent evaluation = loader.load();
        EvaluationController controller = loader.getController();
        controller.setEvaluation(() -> evaluateSample(facade, recording, expected));
        return evaluation;
    }

    private static EvaluationResult evaluateSample(RadioMonitoringFacade facade, Recording recording,
                                                   List<ExpectedPlay> expected) throws IOException {
        List<Detection> detections = new ArrayList<>();
        facade.scan(recording, new MonitorListener() {
            @Override
            public void onProgress(long processedMs) {
            }

            @Override
            public void onDetection(Detection detection) {
                detections.add(detection);
            }
        });
        return new EvaluationService().evaluate(expected, detections);
    }

    private static TestBroadcast createSampleBroadcast() throws IOException {
        List<Path> clips = new ArrayList<>();
        try {
            var builder = new TestBroadcastBuilder();
            for (DemoClip clip : SAMPLE_CLIPS) {
                Path path = Files.createTempFile("radio-clip-", ".wav");
                clips.add(path);
                writeSampleClip(path, clip);
                builder.addClip(clip.itemId(), path, clip.startMs());
            }
            Path broadcast = Files.createTempFile("radio-broadcast-", ".wav");
            broadcast.toFile().deleteOnExit();
            return builder.build(broadcast, SAMPLE_DURATION_MS);
        } finally {
            for (Path path : clips) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void writeSampleClip(Path path, DemoClip clip) throws IOException {
        int frames = (int) (clip.durationMs() * SAMPLE_RATE / 1_000);
        var samples = ByteBuffer.allocate(frames * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int frame = 0; frame < frames; frame++) {
            double frequency = frame < frames / 2 ? clip.frequency() : clip.frequency() * 1.5;
            double phase = 2 * Math.PI * frequency * frame / SAMPLE_RATE;
            samples.putShort((short) (4_000 * Math.sin(phase)));
        }

        writeWav(path, samples.array(), frames);
    }

    private static void writeWav(Path path, byte[] samples, int frames) throws IOException {
        var format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        try (var stream = new AudioInputStream(new ByteArrayInputStream(samples), format, frames)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, path.toFile());
        }
    }

    private static RadioMonitoringFacade createSampleFacade(List<ExpectedPlay> reportedPlays) {
        RecordingScanner scanner = (input, source, listener) -> {
            listener.onProgress(SAMPLE_DURATION_MS);
            for (ExpectedPlay play : reportedPlays) {
                listener.onDetection(new Detection(input.id(), play.itemId(), play.startMs(), play.endMs(), 0.95));
            }
        };
        return new RadioMonitoringFacade(scanner, recording -> new AudioSource() {
            @Override
            public int sampleRate() {
                return SAMPLE_RATE;
            }

            @Override
            public int readSamples(double[] destination) {
                return destination.length == 0 ? 0 : -1;
            }

            @Override
            public void close() {
            }
        });
    }

    private record DemoClip(long itemId, String title, ContentType type, long startMs, long durationMs, int frequency) {}

    private record DatabaseDemo(ReferenceLibraryService library, BroadcastScanService scans,
                                List<ReferenceItem> references, Path jingle, Path broadcast) {}
}
