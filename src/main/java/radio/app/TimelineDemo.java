package radio.app;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import radio.controller.EvaluationController;
import radio.controller.TimelineController;
import radio.model.application.RadioMonitoringFacade;
import radio.model.audio.AudioSource;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.features.EvaluationResult;
import radio.model.features.EvaluationService;
import radio.model.features.TestBroadcast;
import radio.model.features.TestBroadcast.ExpectedPlay;
import radio.model.features.TestBroadcastBuilder;
import radio.model.monitoring.MonitorListener;
import radio.model.monitoring.RecordingScanner;

public class TimelineDemo extends Application {
    private static final int SAMPLE_RATE = 8_000;
    private static final long SAMPLE_DURATION_MS = 10_000;
    private TimelineController timelineController;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) throws IOException {
        stage.setTitle("Radio Broadcast Monitoring Demo");
        stage.setScene(new Scene(createTabs(), 600, 400));
        stage.show();
    }

    @Override
    public void stop() {
        if (timelineController != null) {
            timelineController.stopPlayback();
        }
    }

    private TabPane createTabs() throws IOException {
        TestBroadcast broadcast = createSampleBroadcast();
        var recording = new Recording(1, broadcast.audioPath(), Instant.EPOCH);
        List<ExpectedPlay> plays = broadcast.expectedPlays();
        var tabs = new TabPane(
                new Tab("Timeline", loadTimeline(createSampleFacade(plays), recording)),
                new Tab("Evaluation", loadEvaluation(createSampleFacade(List.of(plays.getFirst())), recording, broadcast)));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        return tabs;
    }

    private Parent loadTimeline(RadioMonitoringFacade facade, Recording recording) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/timeline.fxml"));
        Parent timeline = loader.load();
        TimelineController controller = loader.getController();
        timelineController = controller;

        var runSampleButton = new Button("Run sample scan");
        runSampleButton.disableProperty().bind(controller.scanningProperty());
        runSampleButton.setOnAction(event -> controller.startScan(facade, recording));

        var content = new BorderPane(timeline);
        content.setBottom(runSampleButton);
        BorderPane.setMargin(runSampleButton, new Insets(0, 16, 16, 16));
        return content;
    }

    private static Parent loadEvaluation(RadioMonitoringFacade facade, Recording recording, TestBroadcast broadcast)
            throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/evaluation.fxml"));
        Parent evaluation = loader.load();
        EvaluationController controller = loader.getController();
        controller.setEvaluation(() -> evaluateSample(facade, recording, broadcast));
        return evaluation;
    }

    private static EvaluationResult evaluateSample(RadioMonitoringFacade facade, Recording recording,
                                                   TestBroadcast broadcast) throws IOException {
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
        return new EvaluationService().evaluate(broadcast, detections);
    }

    private static TestBroadcast createSampleBroadcast() throws IOException {
        Path clip = Files.createTempFile("radio-jingle-", ".wav");
        try {
            writeSampleJingle(clip);
            Path broadcast = Files.createTempFile("radio-broadcast-", ".wav");
            broadcast.toFile().deleteOnExit();
            return new TestBroadcastBuilder()
                    .addClip(42, clip, 2_000)
                    .addClip(42, clip, 6_000)
                    .build(broadcast, SAMPLE_DURATION_MS);
        } finally {
            Files.deleteIfExists(clip);
        }
    }

    private static void writeSampleJingle(Path path) throws IOException {
        int frames = 2 * SAMPLE_RATE;
        var samples = ByteBuffer.allocate(frames * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (int frame = 0; frame < frames; frame++) {
            double frequency = frame < SAMPLE_RATE ? 440 : 660;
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
}
