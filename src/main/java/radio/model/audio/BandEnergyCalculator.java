package radio.model.audio;

public class BandEnergyCalculator {
    static final int BAND_COUNT = 33;
    private static final double MIN_FREQUENCY = 300.0;
    private static final double MAX_FREQUENCY = 2_000.0;

    private final int frameSize;
    private final int[] bandStarts = new int[BAND_COUNT + 1];

    public BandEnergyCalculator(int sampleRate, int frameSize) {
        if (sampleRate <= 0 || frameSize <= 0) {
            throw new IllegalArgumentException("Sample rate and frame size must be positive");
        }
        this.frameSize = frameSize;

        int positiveBinCount = frameSize / 2 + 1;
        double frequencyRatio = MAX_FREQUENCY / MIN_FREQUENCY;
        for (int band = 0; band < BAND_COUNT; band++) {
            double edge = MIN_FREQUENCY * Math.pow(frequencyRatio, (double) band / BAND_COUNT);
            double firstBin = Math.ceil(edge * frameSize / sampleRate);
            bandStarts[band] = (int) Math.min(firstBin, positiveBinCount);
        }
        double lastBin = Math.floor(MAX_FREQUENCY * frameSize / sampleRate);
        bandStarts[BAND_COUNT] = (int) Math.min(lastBin + 1, positiveBinCount);
    }

    public double[] calculate(double[] real, double[] imaginary) {
        if (real.length != frameSize || imaginary.length != frameSize) {
            throw new IllegalArgumentException("FFT arrays must match the frame size");
        }

        double[] energies = new double[BAND_COUNT];
        for (int band = 0; band < BAND_COUNT; band++) {
            for (int bin = bandStarts[band]; bin < bandStarts[band + 1]; bin++) {
                energies[band] += real[bin] * real[bin] + imaginary[bin] * imaginary[bin];
            }
        }
        return energies;
    }
}
