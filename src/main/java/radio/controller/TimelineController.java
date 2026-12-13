package radio.controller;

import java.io.IOException;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongFunction;

import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.LongProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleLongProperty;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.Cursor;
import javafx.scene.control.Button;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TitledPane;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.stage.FileChooser;
import radio.model.application.BroadcastScanService;
import radio.model.application.BroadcastScanService.ScanResult;
import radio.model.application.RadioMonitoringFacade;
import radio.model.domain.BerTrace;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.domain.ReferenceItem;
import radio.model.monitoring.MonitorListener;
import radio.view.TimelinePlot;

public class TimelineController implements MonitorListener {
    private final LongProperty processedMs = new SimpleLongProperty();
    private final ObservableList<Detection> detections = FXCollections.observableArrayList();
    private final ReadOnlyBooleanWrapper scanning = new ReadOnlyBooleanWrapper();
    private final BroadcastPlayer player = new BroadcastPlayer();
    private Recording currentRecording;
    private Path broadcastWav;
    private Task<Long> playback;
    private PlaybackRange playbackRange;
    private long durationMs;
    private volatile double volume = 1.0;
    private boolean updatingScrubber;
    private int scrubPercent = -1;

    @FXML
    private Button scanButton;
    @FXML
    private Button chooseBroadcastButton;
    @FXML
    private Label broadcastNameLabel;
    @FXML
    private Button playButton;
    @FXML
    private Button pauseButton;
    @FXML
    private Button stopButton;
    @FXML
    private Slider volumeSlider;
    @FXML
    private Slider scrubber;
    @FXML
    private Label timecodeLabel;
    @FXML
    private Label durationLabel;
    @FXML
    private CheckMenuItem showTimeline;
    @FXML
    private CheckMenuItem showBerCurve;
    @FXML
    private CheckMenuItem showDetectionList;
    @FXML
    private TimelinePlot timelinePlot;
    @FXML
    private Slider zoomSlider;
    @FXML
    private Label zoomLabel;
    @FXML
    private TitledPane detectionList;
    @FXML
    private Label elapsedTimeLabel;
    @FXML
    private Label scanStatusLabel;
    @FXML
    private Label playbackStatusLabel;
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
        playbackStatusLabel.visibleProperty().bind(playbackStatusLabel.textProperty().isNotEmpty());
        playbackStatusLabel.managedProperty().bind(playbackStatusLabel.visibleProperty());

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
        timelinePlot.timelineVisibleProperty().bindBidirectional(showTimeline.selectedProperty());
        timelinePlot.berVisibleProperty().bindBidirectional(showBerCurve.selectedProperty());
        detectionList.visibleProperty().bind(showDetectionList.selectedProperty());
        detectionList.managedProperty().bind(detectionList.visibleProperty());
        detectionList.textProperty().bind(Bindings.size(detections).asString("Detection list (%d)"));
        timelinePlot.setOnPlay(this::playDetection);
        detections.addListener((ListChangeListener<Detection>) change -> timelinePlot.setDetections(detections));
        detectionTable.getSelectionModel().selectedItemProperty().addListener((property, previous, detection) -> {
            timelinePlot.setSelected(detection);
            if (playbackRange == null && detection != null) {
                updatePosition(detection.startMs());
            }
        });
        volumeSlider.valueProperty().addListener((property, previous, gain) -> volume = gain.doubleValue());
        scrubber.valueProperty().addListener((property, previous, position) -> {
            if (!updatingScrubber) {
                displayPosition(Math.round(position.doubleValue()));
                if (!scrubber.isValueChanging()) {
                    seekPlayback();
                }
            }
        });
        scrubber.valueChangingProperty().addListener((property, previous, dragging) -> {
            if (!dragging) {
                seekPlayback();
            }
        });
        zoomSlider.valueProperty().addListener((property, previous, zoom) -> updateViewport());
        timelinePlot.panBar().valueProperty().addListener((property, previous, offset) -> updateViewport());
        updateViewport();

        detectionTable.setRowFactory(table -> {
            var row = new TableRow<Detection>();
            row.cursorProperty().bind(Bindings.when(row.emptyProperty()).then(Cursor.DEFAULT).otherwise(Cursor.HAND));
            row.setOnMouseClicked(event -> {
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 1 && !row.isEmpty()) {
                    playDetection(row.getItem());
                }
            });
            return row;
        });
        detectionTable.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            Detection selected = detectionTable.getSelectionModel().getSelectedItem();
            if (event.getCode() == KeyCode.ENTER && selected != null) {
                playDetection(selected);
                event.consume();
            }
        });
    }

    public void configureScan(RadioMonitoringFacade facade, Recording recording) {
        currentRecording = recording;
        scanButton.setOnAction(event -> startScan(facade, recording));
        scanButton.disableProperty().bind(scanningProperty());
        updateTransport();
    }

    public void configureDatabaseScan(BroadcastScanService service, Path demoBroadcast) {
        chooseBroadcastButton.setManaged(true);
        chooseBroadcastButton.setVisible(true);
        chooseBroadcastButton.disableProperty().bind(scanning);
        chooseBroadcastButton.setOnAction(event -> chooseBroadcast());
        scanButton.setText("Scan broadcast");
        scanButton.disableProperty().bind(scanning);
        scanButton.setOnAction(event -> scanBroadcast(service));
        setBroadcast(demoBroadcast);
    }

    private void chooseBroadcast() {
        var chooser = new FileChooser();
        chooser.setTitle("Choose broadcast WAV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("WAV audio", "*.wav", "*.WAV"));
        var file = chooser.showOpenDialog(chooseBroadcastButton.getScene().getWindow());
        if (file != null) {
            setBroadcast(file.toPath());
        }
    }

    private void setBroadcast(Path wav) {
        stopPlayback();
        broadcastWav = wav;
        broadcastNameLabel.setText(wav.getFileName().toString());
        currentRecording = null;
        processedMs.set(0);
        detections.clear();
        configureTimeline(0, id -> Optional.empty(), Optional.empty());
        scanStatusLabel.setText("Ready to scan");
    }

    private void scanBroadcast(BroadcastScanService service) {
        Path wav = broadcastWav;
        setBroadcast(wav);
        var task = new Task<ScanResult>() {
            @Override
            protected ScanResult call() throws IOException {
                return service.scan(wav, TimelineController.this::onProgress);
            }
        };
        runScan(task, result -> {
            currentRecording = result.recording();
            configureTimeline(result.durationMs(), id -> Optional.ofNullable(result.references().get(id)),
                    result.berTrace());
            processedMs.set(result.durationMs());
            detections.setAll(result.detections());
        });
    }

    public void configureTimeline(long durationMs, LongFunction<Optional<ReferenceItem>> references,
                                  Optional<BerTrace> berTrace) {
        this.durationMs = durationMs;
        scrubber.setMax(durationMs);
        durationLabel.setText("/ " + timecode(durationMs));
        updatePosition(0);
        updateTransport();
        timelinePlot.configure(durationMs, references, berTrace, broadcastWav == null);
    }

    @FXML
    private void zoomOut() {
        zoomSlider.setValue(zoomSlider.getValue() / 1.25);
    }

    @FXML
    private void zoomIn() {
        zoomSlider.setValue(zoomSlider.getValue() * 1.25);
    }

    private void updateViewport() {
        double zoom = zoomSlider.getValue();
        zoomLabel.setText(String.format(Locale.ROOT, "%.1f×", zoom));
        var pan = timelinePlot.panBar();
        pan.setVisibleAmount(1 / zoom);
        pan.setDisable(zoom == 1);
        timelinePlot.setViewport(zoom, pan.getValue());
    }

    public void startScan(RadioMonitoringFacade facade, Recording recording) {
        if (scanning.get()) {
            return;
        }

        currentRecording = recording;
        var scan = new Task<Void>() {
            @Override
            protected Void call() throws IOException {
                facade.scan(recording, TimelineController.this);
                return null;
            }
        };
        runScan(scan, ignored -> {});
    }

    private <T> void runScan(Task<T> scan, Consumer<T> onComplete) {
        stopPlayback();
        scanning.set(true);
        processedMs.set(0);
        detections.clear();
        updatePosition(0);
        updateTransport();
        scanStatusLabel.setText("Scanning...");

        scan.setOnSucceeded(event -> {
            onComplete.accept(scan.getValue());
            scanStatusLabel.setText(detections.isEmpty() ? "Scan complete. No matches found." : "Scan complete");
            scanning.set(false);
            updateTransport();
        });
        scan.setOnFailed(event -> {
            Throwable failure = scan.getException();
            String message = failure.getMessage();
            scanStatusLabel.setText("Scan failed. "
                    + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
            scanning.set(false);
            updateTransport();
        });
        Thread.startVirtualThread(scan);
    }

    public ReadOnlyBooleanProperty scanningProperty() {
        return scanning.getReadOnlyProperty();
    }

    @FXML
    private void playSelected() {
        long position = Math.round(scrubber.getValue());
        if (playbackRange != null && playbackRange.contains(position)) {
            startPlayback(position, playbackRange);
            return;
        }

        Detection selected = detectionTable.getSelectionModel().getSelectedItem();
        if (selected != null && position >= selected.startMs() && position <= selected.endMs()) {
            long start = position == selected.endMs() ? selected.startMs() : position;
            startPlayback(start, new PlaybackRange(selected.startMs(), selected.endMs(), selected));
        } else if (durationMs > 0) {
            startPlayback(position < durationMs ? position : 0, new PlaybackRange(0, durationMs, null));
        }
    }

    private void playDetection(Detection detection) {
        if (scanning.get()) {
            return;
        }
        if (currentRecording == null || currentRecording.id() != detection.recordingId()) {
            playbackStatusLabel.setText("There is no saved broadcast audio for this detection.");
            return;
        }
        stopPlayback();
        detectionTable.getSelectionModel().select(detection);
        startPlayback(detection.startMs(), new PlaybackRange(detection.startMs(), detection.endMs(), detection));
    }

    private void startPlayback(long position, PlaybackRange range) {
        Recording recording = currentRecording;
        if (recording == null || recording.audioPath() == null) {
            playbackStatusLabel.setText("There is no saved broadcast audio.");
            return;
        }

        cancelPlaybackTask();
        playbackRange = range;
        timelinePlot.setPlaying(range.detection());
        var task = new Task<Long>() {
            @Override
            protected Long call() throws Exception {
                player.play(recording.audioPath(), position, range.endMs(),
                        this::isCancelled, () -> volume, this::updateValue);
                return range.endMs();
            }
        };
        playback = task;
        updatePosition(position);
        updateTransport();
        playbackStatusLabel.setText("Playing " + formatTime(position) + " to " + formatTime(range.endMs()));
        task.valueProperty().addListener((property, previous, positionUpdate) -> {
            if (playback == task && positionUpdate != null && !scrubber.isValueChanging()) {
                updatePosition(positionUpdate);
            }
        });
        task.setOnSucceeded(event -> {
            if (playback == task) {
                if (!scrubber.isValueChanging()) {
                    updatePosition(task.getValue());
                }
                stopPlayback();
            }
        });
        task.setOnFailed(event -> {
            if (playback == task) {
                Throwable failure = task.getException();
                String message = failure.getMessage();
                stopPlayback();
                playbackStatusLabel.setText("Playback failed. "
                        + (message == null || message.isBlank() ? failure.getClass().getSimpleName() : message));
            }
        });
        Thread.startVirtualThread(task);
    }

    @FXML
    private void pausePlayback() {
        if (playback != null) {
            cancelPlaybackTask();
            timelinePlot.setPlaying(null);
            updateTransport();
            playbackStatusLabel.setText("Paused at " + formatTime(Math.round(scrubber.getValue())));
        }
    }

    @FXML
    public void stopPlayback() {
        cancelPlaybackTask();
        playbackRange = null;
        timelinePlot.setPlaying(null);
        updateTransport();
        playbackStatusLabel.setText("");
    }

    private void cancelPlaybackTask() {
        Task<Long> active = playback;
        playback = null;
        if (active != null) {
            active.cancel();
        }
    }

    private void seekPlayback() {
        long position = Math.round(scrubber.getValue());
        if (playback != null) {
            if (position >= durationMs) {
                stopPlayback();
            } else {
                PlaybackRange range = playbackRange.contains(position)
                        ? playbackRange : new PlaybackRange(0, durationMs, null);
                startPlayback(position, range);
            }
        } else if (playbackRange != null) {
            if (!playbackRange.contains(position)) {
                playbackRange = position < durationMs ? new PlaybackRange(0, durationMs, null) : null;
            }
            playbackStatusLabel.setText("Paused at " + formatTime(position));
            updateTransport();
        }
    }

    private void updateTransport() {
        boolean playing = playback != null;
        boolean hasAudio = !scanning.get() && currentRecording != null && currentRecording.audioPath() != null
                && durationMs > 0;
        playButton.setDisable(playing || !hasAudio);
        pauseButton.setDisable(!playing);
        stopButton.setDisable(playbackRange == null);
        scrubber.setDisable(!hasAudio);
    }

    private void updatePosition(long position) {
        updatingScrubber = true;
        scrubber.setValue(position);
        updatingScrubber = false;
        displayPosition(position);
    }

    private void displayPosition(long position) {
        timelinePlot.setPlayheadPositionMs(position);
        timecodeLabel.setText(timecode(position));
        int percent = durationMs > 0 ? (int) Math.round(100.0 * position / durationMs) : 0;
        if (percent != scrubPercent) {
            scrubPercent = percent;
            scrubber.setStyle("-scrub-track: linear-gradient(to right, #c94a4a 0%, #c94a4a "
                    + percent + "%, #3b3b3b " + percent + "%, #3b3b3b 100%);");
        }
    }

    private static String timecode(long millis) {
        String time = formatTime(millis);
        return time.substring(0, time.lastIndexOf('.'));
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

    private record PlaybackRange(long startMs, long endMs, Detection detection) {
        boolean contains(long position) {
            return position >= startMs && position < endMs;
        }
    }
}
