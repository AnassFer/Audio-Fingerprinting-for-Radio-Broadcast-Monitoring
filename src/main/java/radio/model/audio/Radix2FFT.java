package radio.model.audio;

public class Radix2FFT {
    static void bitReverse(double[] real, double[] imaginary) {
        if (real == imaginary || real.length != imaginary.length) {
            throw new IllegalArgumentException("Use separate real and imaginary arrays of the same length");
        }
        if (Integer.bitCount(real.length) != 1) {
            throw new IllegalArgumentException("Array length must be a power of two");
        }

        int bitCount = Integer.numberOfTrailingZeros(real.length);
        for (int i = 0; i < real.length; i++) {
            int flipped = reverseBits(i, bitCount);
            if (flipped > i) {
                swap(real, i, flipped);
                swap(imaginary, i, flipped);
            }
        }
    }

    private static int reverseBits(int index, int bitCount) {
        int reversed = 0;
        for (int i = 0; i < bitCount; i++) {
            reversed = (reversed << 1) | (index & 1);
            index >>= 1;
        }
        return reversed;
    }

    private static void swap(double[] values, int first, int second) {
        double value = values[first];
        values[first] = values[second];
        values[second] = value;
    }
}
