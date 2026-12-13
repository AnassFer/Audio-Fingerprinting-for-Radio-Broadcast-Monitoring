package radio.model.domain;

import java.util.List;

public record FingerprintFrame(long frameIndex, int bits, List<Double> reliability) {
    public static final long HOP_MS = 16;

    public FingerprintFrame {
        reliability = List.copyOf(reliability);
        if (frameIndex < 1 || reliability.size() != Integer.SIZE)
            throw new IllegalArgumentException("Expected frame index >= 1 and 32 reliability scores");
        for (double score : reliability)
            if (!Double.isFinite(score) || score < 0)
                throw new IllegalArgumentException("Invalid reliability score");
    }

}
