package radio.model.monitoring;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import radio.model.domain.Detection;
import radio.model.domain.FingerprintFrame;

public class DetectionMerger {

    private static final long MAX_TIMESTAMP_FRAME = Long.MAX_VALUE / FingerprintFrame.HOP_MS;

    private final long recordingId;
    private final long maxGapFrames;
    private final int alignmentToleranceFrames;
    private final Map<Alignment, Play> activePlays = new LinkedHashMap<>();
    private long lastBlockStartFrame;

    public DetectionMerger(long recordingId, long maxGapFrames) {
        this(recordingId, maxGapFrames, 0);
    }

    DetectionMerger(long recordingId, long maxGapFrames, int alignmentToleranceFrames) {
        if (maxGapFrames < 0) {
            throw new IllegalArgumentException("Maximum gap must be nonnegative");
        }
        this.recordingId = recordingId;
        this.maxGapFrames = maxGapFrames;
        this.alignmentToleranceFrames = alignmentToleranceFrames;
    }

    public List<Detection> acceptBlock(long blockStartFrame, List<VerifiedMatch> matches) {
        if (blockStartFrame <= lastBlockStartFrame) {
            throw new IllegalArgumentException("Block starts must be positive and strictly increasing");
        }
        for (VerifiedMatch match : matches) {
            if (match.broadcastStartFrame() != blockStartFrame || match.referenceStartFrame() < 1
                    || match.blockLength() < 1
                    || blockStartFrame > MAX_TIMESTAMP_FRAME - match.blockLength()
                    || !(match.bitErrorRate() >= 0.0 && match.bitErrorRate() <= 1.0)) {
                throw new IllegalArgumentException("Invalid verified match for this block");
            }
        }

        List<Detection> completed = new ArrayList<>();
        var iterator = activePlays.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            Play play = entry.getValue();
            long gap = blockStartFrame - play.endFrame;
            if (gap > maxGapFrames) {
                completed.add(toDetection(entry.getKey(), play));
                iterator.remove();
            }
        }

        for (VerifiedMatch match : matches) {
            Alignment alignment = findAlignment(match);
            Play play = activePlays.computeIfAbsent(alignment, key -> new Play(blockStartFrame));
            play.endFrame = Math.max(play.endFrame, blockStartFrame + match.blockLength());
            play.addBlock(blockStartFrame, match.bitErrorRate());
        }
        lastBlockStartFrame = blockStartFrame;
        return completed;
    }

    public List<Detection> finish() {
        List<Detection> completed = new ArrayList<>();
        for (var entry : activePlays.entrySet()) {
            completed.add(toDetection(entry.getKey(), entry.getValue()));
        }
        activePlays.clear();
        return completed;
    }

    private Alignment findAlignment(VerifiedMatch match) {
        long offset = match.alignmentOffset();
        Alignment exact = new Alignment(match.itemId(), offset);
        if (alignmentToleranceFrames == 0 || activePlays.containsKey(exact)) {
            return exact;
        }

        for (long distance = 1; distance <= alignmentToleranceFrames; distance++) {
            for (long adjacentOffset : new long[] {offset - distance, offset + distance}) {
                Alignment adjacent = new Alignment(match.itemId(), adjacentOffset);
                Play play = activePlays.get(adjacent);
                if (play != null && match.broadcastStartFrame() < play.endFrame) {
                    return adjacent;
                }
            }
        }
        return exact;
    }

    private Detection toDetection(Alignment alignment, Play play) {
        long startMs = play.startFrame * FingerprintFrame.HOP_MS;
        long endMs = play.endFrame * FingerprintFrame.HOP_MS;
        double averageBitErrorRate = play.totalBitErrorRate / play.blockCount;
        return new Detection(recordingId, alignment.itemId(), startMs, endMs,
                1.0 - averageBitErrorRate);
    }

    private record Alignment(long itemId, long offset) {}

    private static class Play {
        private final long startFrame;
        private long endFrame;
        private double totalBitErrorRate;
        private long blockCount;
        private long lastBlockFrame;
        private double lastBlockBitErrorRate;

        private Play(long startFrame) {
            this.startFrame = startFrame;
        }

        private void addBlock(long blockFrame, double bitErrorRate) {
            if (lastBlockFrame != blockFrame) {
                blockCount++;
                totalBitErrorRate += bitErrorRate;
                lastBlockFrame = blockFrame;
                lastBlockBitErrorRate = bitErrorRate;
            } else if (bitErrorRate < lastBlockBitErrorRate) {
                totalBitErrorRate += bitErrorRate - lastBlockBitErrorRate;
                lastBlockBitErrorRate = bitErrorRate;
            }
        }
    }
}
