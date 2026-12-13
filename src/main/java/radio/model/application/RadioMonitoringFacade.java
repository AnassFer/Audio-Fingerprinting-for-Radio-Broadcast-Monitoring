package radio.model.application;

import java.io.Closeable;
import java.io.IOException;
import java.util.Objects;

import radio.model.audio.AudioSource;
import radio.model.domain.Recording;
import radio.model.monitoring.MonitorListener;
import radio.model.monitoring.RecordingScanner;

public class RadioMonitoringFacade {
    private final RecordingScanner scanner;
    private final AudioSourceFactory sourceFactory;

    public RadioMonitoringFacade(RecordingScanner scanner, AudioSourceFactory sourceFactory) {
        this.scanner = Objects.requireNonNull(scanner, "scanner");
        this.sourceFactory = Objects.requireNonNull(sourceFactory, "sourceFactory");
    }

    public void scan(Recording recording, MonitorListener listener) throws IOException {
        AudioSource source = sourceFactory.open(recording);
        try (Closeable closeSource = source::close) {
            scan(recording, source, listener);
        }
    }

    public void scan(Recording recording, AudioSource source, MonitorListener listener) throws IOException {
        scanner.scan(recording, source, listener);
    }

    @FunctionalInterface
    public interface AudioSourceFactory {
        AudioSource open(Recording recording) throws IOException;
    }
}
