package radio.model.application;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import radio.model.audio.FingerprintExtractor;
import radio.model.audio.WavAudioSource;
import radio.model.domain.Detection;
import radio.model.domain.FingerprintFrame;
import radio.model.monitoring.BroadcastMonitor;
import radio.model.monitoring.VerifiedMatch;
import radio.persistence.FingerprintIndex;

public class FingerprintInspection {
    public record Block(int[] broadcast, int[] reference, VerifiedMatch match) {}

    private final FingerprintIndex index;

    public FingerprintInspection(FingerprintIndex index) {
        this.index = index;
    }

    public Block inspect(Path wav, Detection detection) throws IOException {
        long first = detection.startMs() / FingerprintFrame.HOP_MS;
        var frames = new ArrayList<FingerprintFrame>();
        try (var source = new WavAudioSource(wav)) {
            new FingerprintExtractor().extractUntil(source, first + BroadcastMonitor.DEFAULT_BLOCK_SIZE - 1, frame -> {
                if (frame.frameIndex() >= first) {
                    frames.add(frame);
                }
            });
        }
        var match = BroadcastMonitor.defaultMatcher(index).match(frames).stream()
                .filter(m -> m.itemId() == detection.itemId())
                .min(Comparator.comparingDouble(VerifiedMatch::bitErrorRate))
                .orElseThrow(() -> new IOException("The detected block could not be matched to the current library."));
        int[] words = frames.stream().mapToInt(FingerprintFrame::bits).toArray();
        int[] reference = index.readBlock(match.itemId(), match.referenceStartFrame(), words.length);
        if (reference.length != words.length) {
            throw new IOException("The reference block is incomplete.");
        }
        return new Block(words, reference, match);
    }
}
