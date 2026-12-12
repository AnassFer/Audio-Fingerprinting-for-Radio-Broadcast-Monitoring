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
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import javafx.application.Application;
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
import radio.controller.TimelineController;
import radio.model.application.RadioMonitoringFacade;
import radio.model.audio.AudioSource;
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
import radio.model.monitoring.RecordingScanner;
import radio.view.TimelinePlot.BerPoint;

public class TimelineDemo extends Application {
    private static final int SAMPLE_RATE = 8_000;
    private static final long SAMPLE_DURATION_MS = 18_000;
    private static final long JINGLE_ID = 42;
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
        stage.setTitle("Audio Broadcast Monitor — Sample broadcast");
        stage.setScene(new Scene(createWorkspace(), 1080, 680));
        stage.setMinWidth(820);
        stage.setMinHeight(575);
        stage.show();
    }

    @Override
    public void stop() {
        if (timelineController != null) {
            timelineController.stopPlayback();
        }
    }

    private Parent createWorkspace() throws IOException {
        TestBroadcast broadcast = createSampleBroadcast();
        var recording = new Recording(1, broadcast.audioPath(), Instant.EPOCH);
        List<ExpectedPlay> plays = broadcast.expectedPlays();
        List<ExpectedPlay> jingles = plays.stream().filter(play -> play.itemId() == JINGLE_ID).toList();
        Parent timeline = loadTimeline(createSampleFacade(plays), recording);
        Parent library = FXMLLoader.load(TimelineDemo.class.getResource("/radio/view/library.fxml"));
        Parent evaluation = loadEvaluation(createSampleFacade(List.of(jingles.getFirst())), recording, jingles);
        var references = new HashMap<Long, ReferenceItem>();
        for (DemoClip clip : SAMPLE_CLIPS) {
            references.put(clip.itemId(), new ReferenceItem(clip.itemId(), clip.title(), clip.type(),
                    "Demo library", clip.durationMs()));
        }
        timelineController.configureTimeline(SAMPLE_DURATION_MS,
                itemId -> Optional.ofNullable(references.get(itemId)), createSampleTrace(plays));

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
        var mode = new Label("Sample mode");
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

    private static List<BerPoint> createSampleTrace(List<ExpectedPlay> plays) {
        List<BerPoint> trace = new ArrayList<>();
        for (long time = 0; time <= SAMPLE_DURATION_MS; time += 40) {
            double error = 0.82 + 0.025 * Math.sin(time / 83.0) + 0.017 * Math.cos(time / 31.0);
            for (ExpectedPlay play : plays) {
                double inside = Math.min(time - play.startMs(), play.endMs() - time);
                error -= 0.69 * Math.clamp(inside / 180.0, 0, 1);
            }
            trace.add(new BerPoint(time, error));
        }
        return trace;
    }

    private Parent loadTimeline(RadioMonitoringFacade facade, Recording recording) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/timeline.fxml"));
        Parent timeline = loader.load();
        timelineController = loader.getController();
        timelineController.configureScan(facade, recording);
        return timeline;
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

        var format = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
        try (var stream = new AudioInputStream(new ByteArrayInputStream(samples.array()), format, frames)) {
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
}
