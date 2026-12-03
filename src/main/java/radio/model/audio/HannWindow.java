package radio.model.audio;

public class HannWindow {
    private final double[] weights;

    public HannWindow(int frameSize) {
        if (frameSize < 1) {
            throw new IllegalArgumentException("Frame size must be positive");
        }

        weights = new double[frameSize];
        if (frameSize == 1) {
            weights[0] = 1.0;
            return;
        }

        for (int i = 0; i < frameSize; i++) {
            double angle = 2 * Math.PI * i / (frameSize - 1);
            weights[i] = 0.5 * (1 - Math.cos(angle));
        }
    }

    public void apply(double[] frame) {
        if (frame.length != weights.length) {
            throw new IllegalArgumentException("Frame length must match the window size");
        }

        for (int i = 0; i < frame.length; i++) {
            frame[i] *= weights[i];
        }
    }
}
