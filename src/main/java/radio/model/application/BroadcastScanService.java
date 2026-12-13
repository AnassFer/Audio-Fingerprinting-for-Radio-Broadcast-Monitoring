package radio.model.application;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.stream.Collectors;

import radio.model.audio.WavAudioSource;
import radio.model.domain.BerTrace;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.domain.ReferenceItem;
import radio.model.monitoring.MonitorListener;
import radio.persistence.BroadcastRepository;
import radio.persistence.ReferenceRepository;

public class BroadcastScanService {
    private final RadioMonitoringFacade monitor;
    private final ReferenceRepository references;
    private final BroadcastRepository broadcasts;

    public BroadcastScanService(RadioMonitoringFacade monitor, ReferenceRepository references,
                                BroadcastRepository broadcasts) {
        this.monitor = monitor;
        this.references = references;
        this.broadcasts = broadcasts;
    }

    public ScanResult scan(Path wav, LongConsumer progress) throws IOException {
        Map<Long, ReferenceItem> library = references.findAll().stream()
                .collect(Collectors.toUnmodifiableMap(ReferenceItem::id, Function.identity()));
        if (library.isEmpty()) {
            throw new IOException("Import a reference WAV before scanning a broadcast.");
        }

        long duration;
        try (var source = new WavAudioSource(wav)) {
            duration = source.durationMs();
        }
        if (duration == 0) {
            throw new IOException("The broadcast WAV contains no audio.");
        }

        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        var recording = new Recording(id, wav.toAbsolutePath(), Instant.now());
        List<Detection> detections = new ArrayList<>();
        class ScanListener implements MonitorListener {
            private Optional<BerTrace> berTrace = Optional.empty();

            @Override
            public void onProgress(long processedMs) {
                progress.accept(processedMs);
            }

            @Override
            public void onDetection(Detection detection) {
                detections.add(detection);
            }

            @Override
            public void onBerTrace(BerTrace trace) {
                berTrace = Optional.of(trace);
            }
        }
        var listener = new ScanListener();
        monitor.scan(recording, listener);
        broadcasts.saveScan(recording, detections);
        return new ScanResult(recording, duration, library, List.copyOf(detections), listener.berTrace);
    }

    public record ScanResult(Recording recording, long durationMs, Map<Long, ReferenceItem> references,
                             List<Detection> detections, Optional<BerTrace> berTrace) {}
}
