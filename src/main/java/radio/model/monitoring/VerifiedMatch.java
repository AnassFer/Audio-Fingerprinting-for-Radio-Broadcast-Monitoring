package radio.model.monitoring;

public record VerifiedMatch(
        long itemId,
        long broadcastStartFrame,
        long referenceStartFrame,
        int blockLength,
        double bitErrorRate
) {
    public long alignmentOffset() {
        return broadcastStartFrame - referenceStartFrame;
    }
}