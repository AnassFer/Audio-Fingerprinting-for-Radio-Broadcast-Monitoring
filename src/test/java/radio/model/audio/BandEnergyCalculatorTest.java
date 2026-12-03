package radio.model.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BandEnergyCalculatorTest {
    private static final int SAMPLE_RATE = 8_000;
    private static final int FRAME_SIZE = 1_024;

    @Test
    void addsTheEnergyOfBinsInTheSameBand() {
        BandEnergyCalculator calculator = new BandEnergyCalculator(SAMPLE_RATE, FRAME_SIZE);
        double[] real = new double[FRAME_SIZE];
        double[] imaginary = new double[FRAME_SIZE];
        real[39] = 3;
        imaginary[39] = 4;
        real[40] = 12;
        imaginary[40] = 5;
        real[41] = 2;
        double[] expected = new double[33];
        expected[0] = 194;
        expected[1] = 4;

        double[] energies = calculator.calculate(real, imaginary);

        assertArrayEquals(expected, energies);
    }

    @Test
    void usesOnlyBinsInTheFrequencyRange() {
        BandEnergyCalculator calculator = new BandEnergyCalculator(SAMPLE_RATE, FRAME_SIZE);
        double[] real = new double[FRAME_SIZE];
        double[] imaginary = new double[FRAME_SIZE];
        real[38] = 10;
        real[256] = 5;
        real[257] = 10;
        real[768] = 10;
        double[] expected = new double[33];
        expected[32] = 25;

        double[] energies = calculator.calculate(real, imaginary);

        assertArrayEquals(expected, energies);
    }

    @Test
    void putsA500HzSineWaveInTheExpectedBand() {
        BandEnergyCalculator calculator = new BandEnergyCalculator(SAMPLE_RATE, FRAME_SIZE);
        double[] real = sineWave(500);
        double[] imaginary = new double[FRAME_SIZE];
        Radix2FFT.transform(real, imaginary);
        double[] expected = new double[33];
        expected[8] = 262_144;

        double[] energies = calculator.calculate(real, imaginary);

        assertArrayEquals(expected, energies, 0.000001);
    }

    @Test
    void rejectsArraysOfTheWrongLength() {
        BandEnergyCalculator calculator = new BandEnergyCalculator(SAMPLE_RATE, FRAME_SIZE);
        double[] real = new double[FRAME_SIZE];
        double[] imaginary = new double[FRAME_SIZE / 2];

        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(real, imaginary));
    }

    private static double[] sineWave(double frequency) {
        double[] samples = new double[FRAME_SIZE];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = Math.sin(2 * Math.PI * frequency * i / SAMPLE_RATE);
        }
        return samples;
    }
}
