package radio.app;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;

import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;
import radio.controller.TimelineController;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.monitoring.RecordingScanner;

public class TimelineDemo extends Application {
    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) throws IOException {
        var loader = new FXMLLoader(TimelineDemo.class.getResource("/radio/view/timeline.fxml"));
        Parent timeline = loader.load();
        TimelineController controller = loader.getController();

        var runSampleButton = new Button("Run sample scan");
        runSampleButton.setOnAction(event -> {
            runSampleButton.setDisable(true);
            Thread.startVirtualThread(() -> runSampleScan(controller));
        });

        var content = new BorderPane(timeline);
        content.setBottom(runSampleButton);
        BorderPane.setMargin(runSampleButton, new Insets(0, 16, 16, 16));
        stage.setTitle("Broadcast Timeline Demo");
        stage.setScene(new Scene(content, 600, 360));
        stage.show();
    }

    private static void runSampleScan(TimelineController controller) {
        var recording = new Recording(1, null, Instant.EPOCH);
        RecordingScanner scanner = (input, source, listener) -> {
            listener.onProgress(5_000);
            listener.onDetection(new Detection(input.id(), 42, 2_000, 4_000, 0.95));
        };
        try {
            scanner.scan(recording, null, controller);
        } catch (IOException exception) {
            throw new UncheckedIOException("Sample scan failed", exception);
        }
    }
}
