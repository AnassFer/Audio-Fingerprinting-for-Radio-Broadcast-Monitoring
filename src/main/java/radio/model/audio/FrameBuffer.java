package radio.model.audio;

import java.io.IOException;

public class FrameBuffer {
    private final AudioSource source;
    private final int hopSize;
    private final double[] frame;
    private final double[] inputBuffer = new double[4096];
    private int frameCount;
    private int inputPosition;
    private int inputCount;

    public FrameBuffer(AudioSource source, int frameSize, int hopSize) {
        if (frameSize <= 0 || hopSize <= 0 || hopSize > frameSize) {
            throw new IllegalArgumentException("Hop size must be between 1 and the frame size");
        }
        this.source = source;
        this.hopSize = hopSize;
        this.frame = new double[frameSize];
    }

    public boolean readFrame(double[] destination) throws IOException {
        if (destination.length != frame.length) {
            throw new IllegalArgumentException("Destination must match the frame size");
        }

        while (frameCount < frame.length) {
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

            int count = Math.min(inputCount - inputPosition, frame.length - frameCount);
            System.arraycopy(inputBuffer, inputPosition, frame, frameCount, count);
            inputPosition += count;
            frameCount += count;
        }

        System.arraycopy(frame, 0, destination, 0, frame.length);
        frameCount = frame.length - hopSize;
        System.arraycopy(frame, hopSize, frame, 0, frameCount);
        return true;
    }
}
