package radio.model.monitoring;

import radio.model.audio.AudioSource;
import radio.model.domain.Recording;
import java.io.IOException;

public class BroadcastMonitor implements RecordingScanner {
    @Override
    public void scan(Recording recording, AudioSource source, MonitorListener listener) throws IOException {
        throw new UnsupportedOperationException("BroadcastMonitor is awaiting implementation");
    }
}
