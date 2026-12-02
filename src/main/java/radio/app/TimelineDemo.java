package radio.app;

import java.io.IOException;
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
import radio.model.application.RadioMonitoringFacade;
import radio.model.audio.AudioSource;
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

        var recording = new Recording(1, null, Instant.EPOCH);
        RadioMonitoringFacade facade = createSampleFacade();
        var runSampleButton = new Button("Run sample scan");
        runSampleButton.disableProperty().bind(controller.scanningProperty());
        runSampleButton.setOnAction(event -> controller.startScan(facade, recording));

        var content = new BorderPane(timeline);
        content.setBottom(runSampleButton);
        BorderPane.setMargin(runSampleButton, new Insets(0, 16, 16, 16));
        stage.setTitle("Broadcast Timeline Demo");
        stage.setScene(new Scene(content, 600, 360));
        stage.show();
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
