package radio.model.monitoring;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import radio.model.audio.AudioSource;
import radio.model.audio.FrameExtractor;
import radio.model.domain.BerTrace;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.Recording;
import radio.persistence.FingerprintIndex;

public class BroadcastMonitor implements RecordingScanner {

    private static final int PROGRESS_INTERVAL_FRAMES = 16;
    private static final int BER_INTERVAL_FRAMES = 16;
    public static final int DEFAULT_BLOCK_SIZE = 64;
    private static final int DEFAULT_BITS_TO_TRY = 6;
    private static final double DEFAULT_MAX_BIT_ERROR_RATE = 0.24;
    private static final long DEFAULT_MAX_GAP_FRAMES = 4;
    private static final int DEFAULT_ALIGNMENT_TOLERANCE_FRAMES = 2;

    private final FrameExtractor extractor;
    private final FingerprintMatcher matcher;
    private final int blockSize;
    private final long maxGapFrames;
    private final int alignmentToleranceFrames;

    public BroadcastMonitor(FrameExtractor extractor, FingerprintIndex index) {
        this(extractor, defaultMatcher(index),
                DEFAULT_BLOCK_SIZE, DEFAULT_MAX_GAP_FRAMES, DEFAULT_ALIGNMENT_TOLERANCE_FRAMES);
    }

    public static FingerprintMatcher defaultMatcher(FingerprintIndex index) {
        return new FingerprintMatcher(Objects.requireNonNull(index),
                new LeastReliableBitCandidates(DEFAULT_BITS_TO_TRY, true), DEFAULT_MAX_BIT_ERROR_RATE);
    }

    public BroadcastMonitor(
            FrameExtractor extractor,
            FingerprintMatcher matcher,
            int blockSize,
            long maxGapFrames
    ) {
        this(extractor, matcher, blockSize, maxGapFrames, 0);
    }

    private BroadcastMonitor(
            FrameExtractor extractor,
            FingerprintMatcher matcher,
            int blockSize,
            long maxGapFrames,
            int alignmentToleranceFrames
    ) {
        if (blockSize < 1 || maxGapFrames < 0) {
            throw new IllegalArgumentException("Block size must be positive and maximum gap nonnegative");
        }
        this.extractor = Objects.requireNonNull(extractor);
        this.matcher = Objects.requireNonNull(matcher);
        this.blockSize = blockSize;
        this.maxGapFrames = maxGapFrames;
        this.alignmentToleranceFrames = alignmentToleranceFrames;
    }

    @Override
    public void scan(Recording recording, AudioSource source, MonitorListener listener) throws IOException {
        DetectionMerger merger = new DetectionMerger(recording.id(), maxGapFrames, alignmentToleranceFrames);
        List<FingerprintFrame> block = new ArrayList<>();
        List<BerTrace.Point> berPoints = new ArrayList<>();
        listener.onProgress(0);

        extractor.extract(source, frame -> {
            if (!block.isEmpty() && frame.frameIndex() - block.getLast().frameIndex() != 1) {
                throw new IllegalArgumentException("Broadcast frames must be consecutive");
            }
            boolean blockWasFull = block.size() == blockSize;
            if (blockWasFull) {
                block.removeFirst();
            }
            block.add(frame);

            if (block.size() == blockSize) {
                long blockStart = block.getFirst().frameIndex();
                var result = matcher.matchBlock(block);
                merger.acceptBlock(blockStart, result.matches()).forEach(listener::onDetection);
                if (!blockWasFull || (blockStart - 1) % BER_INTERVAL_FRAMES == 0) {
                    result.bestBitErrorRate().ifPresent(ber -> berPoints.add(
                            new BerTrace.Point(blockStart * FingerprintFrame.HOP_MS, ber)));
                }
            }
            if (frame.frameIndex() % PROGRESS_INTERVAL_FRAMES == 0) {
                listener.onProgress(frame.frameIndex() * FingerprintFrame.HOP_MS);
            }
        });

        merger.finish().forEach(listener::onDetection);
        if (!block.isEmpty()) {
            long lastFrame = block.getLast().frameIndex();
            if (lastFrame % PROGRESS_INTERVAL_FRAMES != 0) {
                listener.onProgress(lastFrame * FingerprintFrame.HOP_MS);
            }
        }
        listener.onBerTrace(new BerTrace(berPoints, BER_INTERVAL_FRAMES * FingerprintFrame.HOP_MS,
                matcher.maxBitErrorRate()));
    }
}
