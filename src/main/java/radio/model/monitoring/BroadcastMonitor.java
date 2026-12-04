package radio.model.monitoring;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import radio.model.audio.AudioSource;
import radio.model.audio.FrameExtractor;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.Recording;

public class BroadcastMonitor implements RecordingScanner {

    private static final int PROGRESS_INTERVAL_FRAMES = 16;

    private final FrameExtractor extractor;
    private final FingerprintMatcher matcher;
    private final int blockSize;
    private final long maxGapFrames;

    public BroadcastMonitor(
            FrameExtractor extractor,
            FingerprintMatcher matcher,
            int blockSize,
            long maxGapFrames
    ) {
        if (blockSize < 1 || maxGapFrames < 0) {
            throw new IllegalArgumentException("Block size must be positive and maximum gap nonnegative");
        }
        this.extractor = Objects.requireNonNull(extractor);
        this.matcher = Objects.requireNonNull(matcher);
        this.blockSize = blockSize;
        this.maxGapFrames = maxGapFrames;
    }

    @Override
    public void scan(Recording recording, AudioSource source, MonitorListener listener) throws IOException {
        DetectionMerger merger = new DetectionMerger(recording.id(), maxGapFrames);
        List<FingerprintFrame> block = new ArrayList<>();
        listener.onProgress(0);

        extractor.extract(source, frame -> {
            if (!block.isEmpty() && frame.frameIndex() - block.getLast().frameIndex() != 1) {
                throw new IllegalArgumentException("Broadcast frames must be consecutive");
            }
            if (block.size() == blockSize) {
                block.removeFirst();
            }
            block.add(frame);

            if (block.size() == blockSize) {
                long blockStart = block.getFirst().frameIndex();
                merger.acceptBlock(blockStart, matcher.match(block)).forEach(listener::onDetection);
            }
            if (frame.frameIndex() % PROGRESS_INTERVAL_FRAMES == 0) {
                listener.onProgress(frame.frameIndex() * DetectionMerger.FRAME_HOP_MS);
            }
        });

        merger.finish().forEach(listener::onDetection);
        if (!block.isEmpty()) {
            long lastFrame = block.getLast().frameIndex();
            if (lastFrame % PROGRESS_INTERVAL_FRAMES != 0) {
                listener.onProgress(lastFrame * DetectionMerger.FRAME_HOP_MS);
            }
        }
    }
}
