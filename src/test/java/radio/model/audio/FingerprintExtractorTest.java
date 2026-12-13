package radio.model.audio;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.LongSummaryStatistics;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import radio.model.domain.FingerprintFrame;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FingerprintExtractorTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1_023, 1_024, 1_151})
    void emitsNothingBeforeTheSecondFullFrame(int sampleCount) throws IOException {
        AudioSource source = new ToneSource(sampleCount, 8_000, 71);

        List<FingerprintFrame> frames = extract(source);

        assertTrue(frames.isEmpty());
    }

    @Test
    void numbersFingerprintsStartingAtOne() throws IOException {
        AudioSource source = new ToneSource(8_448, 48_000, 29);

        List<FingerprintFrame> frames = extract(source);

        assertEquals(3, frames.size());
        assertEquals(1L, frames.get(0).frameIndex());
        assertEquals(2L, frames.get(1).frameIndex());
        assertEquals(3L, frames.get(2).frameIndex());
    }

    @Test
    void producesTheSameFingerprintsAcrossChunkSizes() throws IOException {
        AudioSource smallChunks = new ToneSource(10_001, 12_000, 7);
        AudioSource largeChunks = new ToneSource(10_001, 12_000, 4_096);

        List<FingerprintFrame> expected = extract(largeChunks);
        List<FingerprintFrame> actual = extract(smallChunks);

        assertFalse(expected.isEmpty());
        assertEquals(expected, actual);
    }

    @Test
    void emitsFingerprintsBeforeALongStreamEnds() throws IOException {
        int sampleRate = 48_000;
        int sampleCount = 60 * sampleRate;
        ToneSource source = new ToneSource(sampleCount, sampleRate, 257);
        LongSummaryStatistics samplesReadAtEmission = new LongSummaryStatistics();

        new FingerprintExtractor().extract(source, frame -> samplesReadAtEmission.accept(source.position));

        assertEquals(3_742L, samplesReadAtEmission.getCount());
        assertTrue(samplesReadAtEmission.getMin() < sampleCount);
        assertEquals(sampleCount, source.position);
    }

    @Test
    void leavesTheAudioSourceOpenForTheCaller() throws IOException {
        ToneSource source = new ToneSource(1_152, 8_000, 127);

        extract(source);

        assertFalse(source.closed);
    }

    private static List<FingerprintFrame> extract(AudioSource source) throws IOException {
        List<FingerprintFrame> frames = new ArrayList<>();
        new FingerprintExtractor().extract(source, frames::add);
        return frames;
    }

    private static class ToneSource implements AudioSource {
        private final int sampleCount;
        private final int sampleRate;
        private final int chunkSize;
        private int position;
        private boolean closed;

        ToneSource(int sampleCount, int sampleRate, int chunkSize) {
            this.sampleCount = sampleCount;
            this.sampleRate = sampleRate;
            this.chunkSize = chunkSize;
        }

        @Override
        public int sampleRate() {
            return sampleRate;
        }

        @Override
        public int readSamples(double[] destination) {
            if (position == sampleCount) {
                return -1;
            }
            int count = Math.min(chunkSize, sampleCount - position);
            count = Math.min(count, destination.length);
            for (int i = 0; i < count; i++) {
                double time = (double) position / sampleRate;
                double amplitude = (double) position / sampleCount;
                destination[i] = amplitude * Math.sin(2 * Math.PI * 500 * time);
                position++;
            }
            return count;
        }

        @Override
        public void close() {
            closed = true;
        }
    }
}
