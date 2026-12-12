package radio.model.audio;

import java.util.ArrayList;
import java.util.List;
import radio.model.domain.FingerprintFrame;

public class SubFingerprintEncoder {
    public static FingerprintFrame encode(long frameIndex, double[] previousEnergies, double[] currentEnergies) {
        if (previousEnergies.length != BandEnergyCalculator.BAND_COUNT
                || currentEnergies.length != BandEnergyCalculator.BAND_COUNT) {
            throw new IllegalArgumentException("Each frame must have 33 band energies");
        }

        int bits = 0;
        List<Double> reliability = new ArrayList<>(Integer.SIZE);
        for (int bit = 0; bit < Integer.SIZE; bit++) {
            double previousGap = previousEnergies[bit] - previousEnergies[bit + 1];
            double currentGap = currentEnergies[bit] - currentEnergies[bit + 1];
            double change = currentGap - previousGap;

            if (change > 0) {
                bits |= 1 << bit;
            }
            reliability.add(Math.abs(change));
        }
        return new FingerprintFrame(frameIndex, bits, reliability);
    }
}
