package radio.model.monitoring;

import radio.model.domain.BerTrace;
import radio.model.domain.Detection;

public interface MonitorListener {
    void onProgress(long processedMs);
    void onDetection(Detection detection);

    default void onBerTrace(BerTrace trace) {}
}
