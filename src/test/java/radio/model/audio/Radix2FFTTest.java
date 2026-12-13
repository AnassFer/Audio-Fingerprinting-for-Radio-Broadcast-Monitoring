package radio.model.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Radix2FFTTest {
    private static final double TOLERANCE = 0.000000001;

    @Test
    void matchesADirectDft() {
        double[] real = {1, -2, 3, 4, -1, 0, 2, 5};
        double[] imaginary = {0, 1, -1, 2, 0, -2, 1, 0};
        double[] expectedReal = new double[real.length];
        double[] expectedImaginary = new double[real.length];
        directDft(real, imaginary, expectedReal, expectedImaginary);

        Radix2FFT.transform(real, imaginary);

        assertArrayEquals(expectedReal, real, TOLERANCE);
        assertArrayEquals(expectedImaginary, imaginary, TOLERANCE);
    }

    @Test
    void findsTheFrequencyOfASineWave() {
        int size = 1_024;
        int bin = 64;
        double[] real = sineWave(size, bin);
        double[] imaginary = new double[size];

        Radix2FFT.transform(real, imaginary);

        assertEquals(0.0, real[bin], TOLERANCE);
        assertEquals(-size / 2.0, imaginary[bin], TOLERANCE);
        assertEquals(size / 2.0, imaginary[size - bin], TOLERANCE);
        assertEquals(0.0, imaginary[bin + 1], TOLERANCE);
    }

    @Test
    void reordersRealAndImaginaryValuesTogether() {
        double[] real = {0, 1, 2, 3, 4, 5, 6, 7};
        double[] imaginary = {10, 11, 12, 13, 14, 15, 16, 17};

        Radix2FFT.bitReverse(real, imaginary);

        assertArrayEquals(new double[]{0, 4, 2, 6, 1, 5, 3, 7}, real);
        assertArrayEquals(new double[]{10, 14, 12, 16, 11, 15, 13, 17}, imaginary);
    }

    @Test
    void keepsASingleValueInPlace() {
        double[] real = {2};
        double[] imaginary = {3};

        Radix2FFT.bitReverse(real, imaginary);

        assertEquals(2.0, real[0]);
        assertEquals(3.0, imaginary[0]);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 3})
    void rejectsLengthsThatAreNotPowersOfTwo(int length) {
        double[] real = new double[length];
        double[] imaginary = new double[length];

        assertThrows(IllegalArgumentException.class, () -> Radix2FFT.bitReverse(real, imaginary));
    }

    @Test
    void rejectsArraysOfDifferentLengths() {
        double[] real = new double[4];
        double[] imaginary = new double[2];

        assertThrows(IllegalArgumentException.class, () -> Radix2FFT.bitReverse(real, imaginary));
    }

    @Test
    void rejectsTheSameArrayForBothParts() {
        double[] values = new double[4];

        assertThrows(IllegalArgumentException.class, () -> Radix2FFT.bitReverse(values, values));
    }

    private static void directDft(double[] real, double[] imaginary,
                                  double[] expectedReal, double[] expectedImaginary) {
        for (int bin = 0; bin < real.length; bin++) {
            for (int sample = 0; sample < real.length; sample++) {
                double angle = -2 * Math.PI * bin * sample / real.length;
                double cosine = Math.cos(angle);
                double sine = Math.sin(angle);
                expectedReal[bin] += real[sample] * cosine - imaginary[sample] * sine;
                expectedImaginary[bin] += real[sample] * sine + imaginary[sample] * cosine;
            }
        }
    }

    private static double[] sineWave(int size, int bin) {
        double[] samples = new double[size];
        for (int i = 0; i < size; i++) {
            samples[i] = Math.sin(2 * Math.PI * bin * i / size);
        }
        return samples;
    }
}
