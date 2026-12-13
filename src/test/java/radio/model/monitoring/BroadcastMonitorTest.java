package radio.model.monitoring;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import radio.model.audio.FrameExtractor;
import radio.model.domain.BerTrace;
import radio.model.domain.Detection;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.Recording;
import radio.persistence.FingerprintIndex;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BroadcastMonitorTest {
    @Test
    void reportsBestMeasuredBerForSampledBlocksAndSkipsBlocksWithoutComparisons() throws Exception {
        int matchingBits = 1;
        int rejectedBits = 0xffff0000;
        Map<Integer, List<IndexHit>> hits = Map.of(
                matchingBits, List.of(new IndexHit(matchingBits, 1, 1)),
                rejectedBits, List.of(new IndexHit(rejectedBits, 2, 1), new IndexHit(rejectedBits, 3, 1)));
        Map<Long, Integer> referenceBits = Map.of(1L, matchingBits, 2L, 0, 3L, 0xff000000);
        FingerprintIndex index = new FingerprintIndex() {
            @Override
            public List<IndexHit> lookup(Set<Integer> values) {
                return hits.getOrDefault(values.iterator().next(), List.of());
            }

            @Override
            public int[] readBlock(long itemId, long firstFrame, int count) {
                return new int[] {referenceBits.get(itemId)};
            }
        };
        FrameExtractor extractor = (source, sink) -> {
            List<Double> reliability = Collections.nCopies(32, 1.0);
            Map<Integer, Integer> streamBits = Map.of(1, matchingBits, 33, rejectedBits);
            for (int frame = 1; frame <= 33; frame++) {
                sink.accept(new FingerprintFrame(frame, streamBits.getOrDefault(frame, 0), reliability));
            }
        };
        var matcher = new FingerprintMatcher(index, frame -> Set.of(frame.bits()), 0.24);
        var monitor = new BroadcastMonitor(extractor, matcher, 1, 0);
        var detections = new ArrayList<Detection>();
        var traces = new ArrayList<BerTrace>();

        monitor.scan(new Recording(1, Path.of("broadcast.wav"), Instant.EPOCH), null, new MonitorListener() {
            @Override
            public void onProgress(long processedMs) {}

            @Override
            public void onDetection(Detection detection) {
                detections.add(detection);
            }

            @Override
            public void onBerTrace(BerTrace trace) {
                traces.add(trace);
            }
        });

        assertEquals(List.of(new Detection(1, 1, 16, 32, 1.0)), detections);
        var points = List.of(new BerTrace.Point(16, 0.0), new BerTrace.Point(528, 0.25));
        assertEquals(List.of(new BerTrace(points, 256, 0.24)), traces);
    }
}
