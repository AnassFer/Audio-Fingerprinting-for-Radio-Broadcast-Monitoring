package radio.model.audio;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MicrophoneAudioSourceTest {
    private static final AudioFormat FORMAT = new AudioFormat(44_100, 16, 1, true, false);

    @Test
    void reportsTheCaptureSampleRate() throws IOException {
        try (MicrophoneAudioSource source = sourceWithSamples((short) 0)) {
            assertEquals(44_100, source.sampleRate());
        }
    }

    @Test
    void convertsSignedPcmToMonoSamples() throws IOException {
        double[] samples = new double[5];
        try (MicrophoneAudioSource source = sourceWithSamples(
                Short.MIN_VALUE, (short) -16_384, (short) 0, (short) 16_384, Short.MAX_VALUE)) {
            int count = source.readSamples(samples);

            assertEquals(5, count);
            assertArrayEquals(new double[]{-1, -0.5, 0, 0.5, 32_767 / 32_768.0}, samples);
        }
    }

    @Test
    void readsSuccessiveChunksUntilTheEnd() throws IOException {
        double[] first = new double[2];
        double[] second = new double[2];
        try (MicrophoneAudioSource source = sourceWithSamples((short) 0, (short) 8_192, (short) -8_192)) {
            int firstCount = source.readSamples(first);
            int secondCount = source.readSamples(second);
            int end = source.readSamples(second);

            assertEquals(2, firstCount);
            assertEquals(1, secondCount);
            assertEquals(-1, end);
            assertArrayEquals(new double[]{0, 0.25}, first);
            assertEquals(-0.25, second[0]);
        }
    }

    @Test
    void returnsZeroForAnEmptyDestination() throws IOException {
        try (MicrophoneAudioSource source = sourceWithSamples((short) 0)) {
            int count = source.readSamples(new double[0]);

            assertEquals(0, count);
        }
    }

    @Test
    void closesTheCaptureStream() throws IOException {
        CaptureInputStream capture = new CaptureInputStream();
        MicrophoneAudioSource source = new MicrophoneAudioSource(new AudioInputStream(capture, FORMAT, 1));

        source.close();

        assertTrue(capture.closed);
        assertEquals(-1, source.readSamples(new double[1]));
    }

    private static MicrophoneAudioSource sourceWithSamples(short... samples) {
        ByteBuffer bytes = ByteBuffer.allocate(samples.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (short sample : samples) {
            bytes.putShort(sample);
        }
        ByteArrayInputStream input = new ByteArrayInputStream(bytes.array());
        return new MicrophoneAudioSource(new AudioInputStream(input, FORMAT, samples.length));
    }

    private static class CaptureInputStream extends ByteArrayInputStream {
        private boolean closed;

        CaptureInputStream() {
            super(new byte[Short.BYTES]);
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
