package radio.model.audio;

import java.io.IOException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameBufferTest {
    private static final int FRAME_SIZE = 1_024;
    private static final int HOP_SIZE = 128;

    @Test
    void readsOverlappingFrames() throws IOException {
        AudioSource source = new CountingSource(1_152);
        FrameBuffer frames = new FrameBuffer(source, FRAME_SIZE, HOP_SIZE);
        double[] first = new double[FRAME_SIZE];
        double[] second = new double[FRAME_SIZE];

        boolean readFirst = frames.readFrame(first);
        boolean readSecond = frames.readFrame(second);

        assertTrue(readFirst);
        assertTrue(readSecond);
        assertEquals(0.0, first[0]);
        assertEquals(1_023.0, first[1_023]);
        assertEquals(128.0, second[0]);
        assertEquals(1_023.0, second[895]);
        assertEquals(1_151.0, second[1_023]);
    }

    @Test
    void skipsAnIncompleteFinalFrame() throws IOException {
        AudioSource source = new CountingSource(1_151);
        FrameBuffer frames = new FrameBuffer(source, FRAME_SIZE, HOP_SIZE);
        double[] output = new double[FRAME_SIZE];

        boolean readFirst = frames.readFrame(output);
        boolean readSecond = frames.readFrame(output);

        assertTrue(readFirst);
        assertFalse(readSecond);
    }

    @Test
    void rejectsAHopLargerThanTheFrame() {
        AudioSource source = new CountingSource(0);

        assertThrows(IllegalArgumentException.class, () -> new FrameBuffer(source, 1_024, 1_025));
    }

    private static class CountingSource implements AudioSource {
        private final int sampleCount;
        private int position;

        CountingSource(int sampleCount) {
            this.sampleCount = sampleCount;
        }

        @Override
        public int sampleRate() {
            return 8_000;
        }

        @Override
        public int readSamples(double[] destination) {
            if (position == sampleCount) {
                return -1;
            }
            int count = Math.min(127, sampleCount - position);
            count = Math.min(count, destination.length);
            for (int i = 0; i < count; i++) {
                destination[i] = position++;
            }
            return count;
        }

        @Override
        public void close() {
        }
    }
}
