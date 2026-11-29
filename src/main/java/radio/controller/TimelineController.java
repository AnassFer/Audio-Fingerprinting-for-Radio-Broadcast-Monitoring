package radio.controller;

import radio.model.domain.Detection;
import radio.model.monitoring.MonitorListener;

public class TimelineController implements MonitorListener {
    @Override
    public void onProgress(long processedMs) {
        throw new UnsupportedOperationException("TimelineController is awaiting implementation");
    }

    @Override
    public void onDetection(Detection detection) {
        throw new UnsupportedOperationException("TimelineController is awaiting implementation");
    }
}
