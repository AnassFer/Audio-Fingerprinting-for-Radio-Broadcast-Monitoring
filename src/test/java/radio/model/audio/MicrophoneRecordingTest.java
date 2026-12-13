package radio.model.audio;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class MicrophoneRecordingTest {
    @Test
    void stoppedCaptureDrainsAndReopensAsTheSameWav(@TempDir Path folder) throws Exception {
        Path wav = Files.createFile(folder.resolve("broadcast.wav"));
        var stop = new AtomicBoolean();
        AudioSource input = new AudioSource() {
            public int sampleRate() { return 8000; }
            public int readSamples(double[] buffer) {
                for (int i = 0; i < 80; i++) {
                    buffer[i] = i / 128.0;
                }
                stop.set(true);
                return 80;
            }
            public void close() {}
        };
        var samples = new double[80];
        try (var stream = new MicrophoneRecording(wav, input, stop::get)) {
            assertEquals(80, stream.readSamples(samples));
            assertEquals(-1, stream.readSamples(samples));
            assertEquals(10, stream.durationMs());
        }
        try (var source = new WavAudioSource(wav)) {
            var saved = new double[80];
            assertEquals(10, source.durationMs());
            assertEquals(80, source.readSamples(saved));
            assertArrayEquals(samples, saved, 0.0001);
        }
    }
}
