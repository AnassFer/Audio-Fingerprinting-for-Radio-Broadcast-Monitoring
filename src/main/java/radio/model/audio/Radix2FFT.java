package radio.model.audio;

public class Radix2FFT {
    public static void transform(double[] real, double[] imaginary) {
        bitReverse(real, imaginary);

        for (int halfSize = 1; halfSize < real.length; halfSize *= 2) {
            int blockSize = 2 * halfSize;
            for (int offset = 0; offset < halfSize; offset++) {
                double angle = -2 * Math.PI * offset / blockSize;
                double cosine = Math.cos(angle);
                double sine = Math.sin(angle);

                for (int first = offset; first < real.length; first += blockSize) {
                    int second = first + halfSize;
                    double rotatedReal = real[second] * cosine - imaginary[second] * sine;
                    double rotatedImaginary = real[second] * sine + imaginary[second] * cosine;

                    real[second] = real[first] - rotatedReal;
                    imaginary[second] = imaginary[first] - rotatedImaginary;
                    real[first] += rotatedReal;
                    imaginary[first] += rotatedImaginary;
                }
            }
        }
    }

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
