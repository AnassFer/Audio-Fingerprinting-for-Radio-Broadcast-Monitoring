package radio.model.monitoring;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import radio.model.domain.Detection;

public class DetectionMerger {

    private static final long FRAME_HOP_MS = 16;
    private static final long MAX_TIMESTAMP_FRAME = Long.MAX_VALUE / FRAME_HOP_MS;

    private final long recordingId;
    private final long maxGapFrames;
    private final Map<Alignment, Play> activePlays = new LinkedHashMap<>();
    private long lastBlockStartFrame;

    public DetectionMerger(long recordingId, long maxGapFrames) {
        if (maxGapFrames < 0) {
            throw new IllegalArgumentException("Maximum gap must be nonnegative");
        }
        this.recordingId = recordingId;
        this.maxGapFrames = maxGapFrames;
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
            Alignment alignment = new Alignment(match.itemId(), match.alignmentOffset());
            Play play = activePlays.computeIfAbsent(alignment, key -> new Play(blockStartFrame));
            play.endFrame = Math.max(play.endFrame, blockStartFrame + match.blockLength());
            play.totalBitErrorRate += match.bitErrorRate();
            play.blockCount++;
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

    private Detection toDetection(Alignment alignment, Play play) {
        long startMs = play.startFrame * FRAME_HOP_MS;
        long endMs = play.endFrame * FRAME_HOP_MS;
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

        private Play(long startFrame) {
            this.startFrame = startFrame;
        }
    }
}
