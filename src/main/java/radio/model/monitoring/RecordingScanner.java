package radio.model.monitoring;

import radio.model.audio.AudioSource;
import radio.model.domain.Recording;
import java.io.IOException;

public interface RecordingScanner {
    void scan(Recording recording, AudioSource source, MonitorListener listener) throws IOException;
}
