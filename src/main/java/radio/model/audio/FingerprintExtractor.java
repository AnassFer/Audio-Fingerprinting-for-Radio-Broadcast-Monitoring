package radio.model.audio;

import java.io.IOException;
import java.util.Arrays;
import java.util.function.Consumer;
import radio.model.domain.FingerprintFrame;

public class FingerprintExtractor implements FrameExtractor {
    private static final int SAMPLE_RATE = 8_000;
    private static final int FRAME_SIZE = 1_024;
    private static final int HOP_SIZE = 128;

    private final HannWindow window = new HannWindow(FRAME_SIZE);
    private final BandEnergyCalculator bandEnergy = new BandEnergyCalculator(SAMPLE_RATE, FRAME_SIZE);

    @Override
    public void extract(AudioSource source, Consumer<FingerprintFrame> sink) throws IOException {
        extractUntil(source, Long.MAX_VALUE, sink);
    }

    public void extractUntil(AudioSource source, long lastFrame, Consumer<FingerprintFrame> sink) throws IOException {
        Resampler resampler = new Resampler(source, SAMPLE_RATE);
        FrameBuffer frames = new FrameBuffer(resampler, FRAME_SIZE, HOP_SIZE);
        double[] real = new double[FRAME_SIZE];
        double[] imaginary = new double[FRAME_SIZE];
        double[] previousEnergies = null;
        long frameIndex = 0;

        while (frameIndex <= lastFrame && frames.readFrame(real)) {
            window.apply(real);
            Arrays.fill(imaginary, 0);
            Radix2FFT.transform(real, imaginary);
            double[] energies = bandEnergy.calculate(real, imaginary);

            if (previousEnergies != null) {
                sink.accept(SubFingerprintEncoder.encode(frameIndex, previousEnergies, energies));
            }
            previousEnergies = energies;
            frameIndex++;
        }
    }
}
