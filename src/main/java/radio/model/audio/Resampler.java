package radio.model.audio;

import java.io.IOException;

public class Resampler implements AudioSource {
    private final AudioSource source;
    private final int inputRate;
    private final int outputRate;
    private final double[] inputBuffer = new double[4096];
    private int inputPosition;
    private int inputCount;
    private double currentSample;
    private int inputUnitsLeft;

    public Resampler(AudioSource source, int outputRate) {
        this.source = source;
        this.inputRate = source.sampleRate();
        this.outputRate = outputRate;
        if (inputRate <= 0 || outputRate <= 0) {
            throw new IllegalArgumentException("Sample rates must be positive");
        }
    }

    @Override
    public int sampleRate() {
        return outputRate;
    }

    @Override
    public int readSamples(double[] destination) throws IOException {
        if (destination.length == 0) {
            return 0;
        }
        if (inputRate == outputRate) {
            return source.readSamples(destination);
        }

        int written = 0;
        while (written < destination.length) {
            int outputUnitsLeft = inputRate;
            double weightedSum = 0;
            while (outputUnitsLeft > 0) {
                if (inputUnitsLeft == 0 && !loadInputSample()) {
                    break;
                }

                int overlap = Math.min(inputUnitsLeft, outputUnitsLeft);
                weightedSum += currentSample * overlap;
                inputUnitsLeft -= overlap;
                outputUnitsLeft -= overlap;
            }

            int coveredUnits = inputRate - outputUnitsLeft;
            if (coveredUnits == 0) {
                break;
            }
            destination[written++] = weightedSum / coveredUnits;
        }
        return written == 0 ? -1 : written;
    }

    private boolean loadInputSample() throws IOException {
        if (inputPosition >= inputCount) {
            if (inputCount < 0) {
                return false;
            }
            inputCount = source.readSamples(inputBuffer);
            inputPosition = 0;
            if (inputCount < 0) {
                return false;
            }
            if (inputCount == 0) {
                throw new IOException("No samples returned");
            }
        }

        currentSample = inputBuffer[inputPosition++];
        inputUnitsLeft = outputRate;
        return true;
    }

    @Override
    public void close() throws IOException {
        source.close();
    }
}
