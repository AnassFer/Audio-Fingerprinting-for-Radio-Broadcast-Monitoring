package radio.model.audio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WavAudioSourceTest {
    private static final int SAMPLE_RATE = 44_100;

    @TempDir
    Path directory;

    private Path stereoWav;

    @BeforeEach
    void createStereoWav() throws IOException {
        stereoWav = directory.resolve("stereo.wav");
        AudioFormat format = new AudioFormat(SAMPLE_RATE, 16, 2, true, false);
        ByteBuffer samples = ByteBuffer.allocate(4 * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        samples.putShort((short) 16_384);
        samples.putShort((short) -16_384);
        samples.putShort((short) 8_192);
        samples.putShort((short) 8_192);

        try (AudioInputStream audio = new AudioInputStream(
                new ByteArrayInputStream(samples.array()), format, 2)) {
            AudioSystem.write(audio, AudioFileFormat.Type.WAVE, stereoWav.toFile());
        }
    }

    @Test
    void keepsOriginalSampleRate() throws IOException {
        try (WavAudioSource source = new WavAudioSource(stereoWav)) {
            assertEquals(SAMPLE_RATE, source.sampleRate());
        }
    }

    @Test
    void averagesStereoChannels() throws IOException {
        double[] samples = new double[2];
        try (WavAudioSource source = new WavAudioSource(stereoWav)) {
            source.readSamples(samples);

            assertEquals(0.0, samples[0], 0.0001);
            assertEquals(0.25, samples[1], 0.0001);
        }
    }

    @Test
    void returnsMinusOneAfterLastSample() throws IOException {
        double[] samples = new double[3];
        try (WavAudioSource source = new WavAudioSource(stereoWav)) {
            int firstRead = source.readSamples(samples);
            int nextRead = source.readSamples(samples);

            assertEquals(2, firstRead);
            assertEquals(-1, nextRead);
        }
    }

    @Test
    void rejectsInvalidWav() throws IOException {
        Path invalidWav = directory.resolve("invalid.wav");
        Files.writeString(invalidWav, "Invalid audio data");

        assertThrows(IOException.class, () -> new WavAudioSource(invalidWav));
    }
}
