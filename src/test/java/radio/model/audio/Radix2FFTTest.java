package radio.model.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class Radix2FFTTest {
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
}
