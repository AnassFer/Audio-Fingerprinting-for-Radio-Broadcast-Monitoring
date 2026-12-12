package radio.model.features;

public record TimeInterval(long startMs, long endMs) {
    public TimeInterval {
        if (startMs < 0 || endMs <= startMs) {
            throw new IllegalArgumentException("Expected a nonnegative start and a later end");
        }
    }
}
