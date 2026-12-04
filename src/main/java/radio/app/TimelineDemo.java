package radio.app;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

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
import radio.model.features.TestBroadcast.ExpectedPlay;
import radio.model.monitoring.MonitorListener;
import radio.model.monitoring.RecordingScanner;

public class TimelineDemo extends Application {
    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) throws IOException {
        stage.setTitle("Radio Broadcast Monitoring Demo");
        stage.setScene(new Scene(createTabs(), 600, 400));
        stage.show();
    }

    private static TabPane createTabs() throws IOException {
        var recording = new Recording(1, null, Instant.EPOCH);
        RadioMonitoringFacade facade = createSampleFacade();
        var tabs = new TabPane(
                new Tab("Timeline", loadTimeline(facade, recording)),
                new Tab("Evaluation", loadEvaluation(facade, recording)));
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        return tabs;
    }

    private static Parent loadTimeline(RadioMonitoringFacade facade, Recording recording) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/timeline.fxml"));
        Parent timeline = loader.load();
        TimelineController controller = loader.getController();

        var runSampleButton = new Button("Run sample scan");
        runSampleButton.disableProperty().bind(controller.scanningProperty());
        runSampleButton.setOnAction(event -> controller.startScan(facade, recording));

        var content = new BorderPane(timeline);
        content.setBottom(runSampleButton);
        BorderPane.setMargin(runSampleButton, new Insets(0, 16, 16, 16));
        return content;
    }

    private static Parent loadEvaluation(RadioMonitoringFacade facade, Recording recording) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/evaluation.fxml"));
        Parent evaluation = loader.load();
        EvaluationController controller = loader.getController();
        controller.setEvaluation(() -> evaluateSample(facade, recording));
        return evaluation;
    }

    private static EvaluationResult evaluateSample(RadioMonitoringFacade facade, Recording recording) throws IOException {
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
        var expected = List.of(new ExpectedPlay(42, 2_000, 4_000), new ExpectedPlay(42, 6_000, 8_000));
        return new EvaluationService().evaluate(expected, detections);
    }

    private static RadioMonitoringFacade createSampleFacade() {
        RecordingScanner scanner = (input, source, listener) -> {
            listener.onProgress(5_000);
            listener.onDetection(new Detection(input.id(), 42, 2_000, 4_000, 0.95));
        };
        return new RadioMonitoringFacade(scanner, recording -> new AudioSource() {
            @Override
            public int sampleRate() {
                return 8_000;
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
