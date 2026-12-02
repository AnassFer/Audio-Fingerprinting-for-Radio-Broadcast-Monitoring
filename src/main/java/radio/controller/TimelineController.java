package radio.controller;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import javafx.application.Platform;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleLongProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import radio.model.application.RadioMonitoringFacade;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.monitoring.MonitorListener;

public class TimelineController implements MonitorListener {
    private final LongProperty processedMs = new SimpleLongProperty();
    private final ObservableList<Detection> detections = FXCollections.observableArrayList();
    private final ReadOnlyBooleanWrapper scanning = new ReadOnlyBooleanWrapper();

    @FXML
    private Label elapsedTimeLabel;
    @FXML
    private Label scanStatusLabel;
    @FXML
    private TableView<Detection> detectionTable;
    @FXML
    private TableColumn<Detection, Long> itemIdColumn;
    @FXML
    private TableColumn<Detection, Long> startColumn;
    @FXML
    private TableColumn<Detection, Long> endColumn;
    @FXML
    private TableColumn<Detection, Double> confidenceColumn;

    @FXML
    private void initialize() {
        elapsedTimeLabel.textProperty().bind(
                processedMs.map(value -> "Elapsed scan time: " + formatTime(value.longValue())));
        scanStatusLabel.visibleProperty().bind(scanStatusLabel.textProperty().isNotEmpty());
        scanStatusLabel.managedProperty().bind(scanStatusLabel.visibleProperty());

        itemIdColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().itemId()));
        startColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().startMs()));
        endColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().endMs()));
        confidenceColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().confidence()));

        NumberFormat percentFormat = NumberFormat.getPercentInstance(Locale.ROOT);
        percentFormat.setMaximumFractionDigits(2);
        startColumn.setCellFactory(column -> formattedCell(TimelineController::formatTime));
        endColumn.setCellFactory(column -> formattedCell(TimelineController::formatTime));
        confidenceColumn.setCellFactory(column -> formattedCell(percentFormat::format));

        SortedList<Detection> sortedDetections = new SortedList<>(detections);
        sortedDetections.comparatorProperty().bind(detectionTable.comparatorProperty());
        detectionTable.setItems(sortedDetections);
    }

    public void startScan(RadioMonitoringFacade facade, Recording recording) {
        if (scanning.get()) {
            return;
        }

        scanning.set(true);
        processedMs.set(0);
        detections.clear();
        scanStatusLabel.setText("Scanning...");

        var scan = new Task<Void>() {
            @Override
            protected Void call() throws IOException {
                facade.scan(recording, TimelineController.this);
                return null;
            }
        };
        scan.setOnSucceeded(event -> {
            scanStatusLabel.setText("Scan complete");
            scanning.set(false);
        });
        scan.setOnFailed(event -> {
            Throwable failure = scan.getException();
            String message = failure.getMessage();
            scanStatusLabel.setText("Scan failed. "
                    + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
            scanning.set(false);
        });
        Thread.startVirtualThread(scan);
    }

    public ReadOnlyBooleanProperty scanningProperty() {
        return scanning.getReadOnlyProperty();
    }

    @Override
    public void onProgress(long processedMs) {
        Platform.runLater(() -> this.processedMs.set(processedMs));
    }

    @Override
    public void onDetection(Detection detection) {
        Platform.runLater(() -> detections.add(detection));
    }

    public long getProcessedMs() {
        return processedMs.get();
    }

    public List<Detection> getDetections() {
        return List.copyOf(detections);
    }

    private static String formatTime(long millis) {
        Duration duration = Duration.ofMillis(millis);
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d",
                duration.toHours(), duration.toMinutesPart(), duration.toSecondsPart(), duration.toMillisPart());
    }

    private static <T> TableCell<Detection, T> formattedCell(Function<T, String> formatter) {
        return new TableCell<>() {
            @Override
            protected void updateItem(T value, boolean empty) {
                super.updateItem(value, empty);
                setText(empty || value == null ? null : formatter.apply(value));
            }
        };
    }
}
