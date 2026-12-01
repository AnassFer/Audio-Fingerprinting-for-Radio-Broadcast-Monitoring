package radio.model.audio;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ResamplerTest {
    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void resamplesAcrossChunkBoundaries(int chunkSize) throws IOException {
        AudioSource source = new SampleSource(12_000, chunkSize, 0, 3, 6);
        Resampler resampler = new Resampler(source, 8_000);
        double[] first = new double[1];
        double[] second = new double[1];

        int firstCount = resampler.readSamples(first);
        int secondCount = resampler.readSamples(second);

        assertEquals(1, firstCount);
        assertEquals(1, secondCount);
        assertEquals(1.0, first[0]);
        assertEquals(5.0, second[0]);
    }

    @Test
    void keepsSamplesAtTheSameRate() throws IOException {
        AudioSource source = new SampleSource(8_000, 3, 0, 3, 6);
        Resampler resampler = new Resampler(source, 8_000);
        double[] output = new double[3];

        int count = resampler.readSamples(output);

        assertEquals(3, count);
        assertArrayEquals(new double[]{0, 3, 6}, output);
    }

    @Test
    void returnsZeroForAnEmptyDestination() throws IOException {
        AudioSource source = new SampleSource(16_000, 2, 0, 2);
        Resampler resampler = new Resampler(source, 8_000);

        int count = resampler.readSamples(new double[0]);

        assertEquals(0, count);
    }

    @Test
    void returnsMinusOneAfterTheLastSample() throws IOException {
        AudioSource source = new SampleSource(16_000, 2, 0, 2);
        Resampler resampler = new Resampler(source, 8_000);
        double[] output = new double[2];

        int firstCount = resampler.readSamples(output);
        int nextCount = resampler.readSamples(output);

        assertEquals(1, firstCount);
        assertEquals(-1, nextCount);
    }

    private static class SampleSource implements AudioSource {
        private final int rate;
        private final int chunkSize;
        private final double[] samples;
        private int position;

        SampleSource(int rate, int chunkSize, double... samples) {
            this.rate = rate;
            this.chunkSize = chunkSize;
            this.samples = samples;
        }

        @Override
        public int sampleRate() {
            return rate;
        }

        @Override
        public int readSamples(double[] destination) {
            if (position == samples.length) {
                return -1;
            }
            int count = Math.min(chunkSize, samples.length - position);
            count = Math.min(count, destination.length);
            System.arraycopy(samples, position, destination, 0, count);
            position += count;
            return count;
        }

        @Override
        public void close() {
        }
    }
}
