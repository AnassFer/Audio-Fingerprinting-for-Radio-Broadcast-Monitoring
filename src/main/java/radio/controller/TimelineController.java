package radio.controller;

import java.util.ArrayList;
import java.util.List;

import javafx.application.Platform;
import radio.model.domain.Detection;
import radio.model.monitoring.MonitorListener;

public class TimelineController implements MonitorListener {
    private long processedMs;
    private final List<Detection> detections = new ArrayList<>();

    @Override
    public void onProgress(long processedMs) {
        Platform.runLater(() -> this.processedMs = processedMs);
    }

    @Override
    public void onDetection(Detection detection) {
        Platform.runLater(() -> detections.add(detection));
    }

    public long getProcessedMs() {
        return processedMs;
    }

    public List<Detection> getDetections() {
        return List.copyOf(detections);
    }
}
