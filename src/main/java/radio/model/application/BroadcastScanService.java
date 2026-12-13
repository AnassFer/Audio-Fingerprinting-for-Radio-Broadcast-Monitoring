package radio.model.application;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.LongConsumer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

import radio.model.audio.WavAudioSource;
import radio.model.audio.MicrophoneAudioSource;
import radio.model.audio.MicrophoneRecording;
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
        return scan(wav, Instant.now(), progress);
    }

    public ScanResult scan(Path wav, Instant startedAt, LongConsumer progress) throws IOException {
        long duration;
        try (var source = new WavAudioSource(wav)) {
            duration = source.durationMs();
        }
        return scan(wav, startedAt, monitor::scan, () -> duration, progress, detection -> {});
    }

    public ScanResult listen(CompletableFuture<Void> stop, LongConsumer progress, Consumer<Detection> liveDetection)
            throws IOException {
        var folder = Files.createDirectories(Path.of(System.getProperty("user.home"), "Radio Monitor", "recordings"));
        Path wav = Files.createTempFile(folder, "broadcast-", ".wav");
        boolean saved = false;
        try (var microphone = new MicrophoneAudioSource();
             var source = new MicrophoneRecording(wav, microphone, stop::isDone)) {
            stop.thenRunAsync(() -> {
                try {
                    microphone.close();
                } catch (IOException error) {
                    throw new java.io.UncheckedIOException(error);
                }
            });
            var result = scan(wav, Instant.now(), (recording, listener) -> monitor.scan(recording, source, listener),
                    source::durationMs, progress, liveDetection);
            saved = true;
            return result;
        } finally {
            if (!saved) {
                Files.deleteIfExists(wav);
            }
        }
    }

    private ScanResult scan(Path wav, Instant startedAt, ScanInput input, LongSupplier length,
                            LongConsumer progress, Consumer<Detection> liveDetection) throws IOException {
        Map<Long, ReferenceItem> library = references.findAll().stream()
                .collect(Collectors.toUnmodifiableMap(ReferenceItem::id, Function.identity()));
        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        var recording = new Recording(id, wav.toAbsolutePath(), startedAt);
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
                liveDetection.accept(detection);
            }

            @Override
            public void onBerTrace(BerTrace trace) {
                berTrace = Optional.of(trace);
            }
        }
        var listener = new ScanListener();
        input.scan(recording, listener);
        long duration = length.getAsLong();
        if (duration == 0) {
            throw new IOException("The recording contains no audio.");
        }
        broadcasts.saveScan(recording, detections);
        return new ScanResult(recording, duration, library, List.copyOf(detections), listener.berTrace);
    }

    public record ScanResult(Recording recording, long durationMs, Map<Long, ReferenceItem> references,
                             List<Detection> detections, Optional<BerTrace> berTrace) {}

    @FunctionalInterface
    private interface ScanInput {
        void scan(Recording recording, MonitorListener listener) throws IOException;
    }
}
