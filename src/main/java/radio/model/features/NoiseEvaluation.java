package radio.model.features;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import radio.model.application.RadioMonitoringFacade;
import radio.model.domain.Detection;
import radio.model.domain.Recording;
import radio.model.monitoring.MonitorListener;

public class NoiseEvaluation {
    public record Trial(double noise, EvaluationResult metrics) {}
    public record Clip(long itemId, Path wav, long startMs, double gain) {}

    private final RadioMonitoringFacade monitor;

    public NoiseEvaluation(RadioMonitoringFacade monitor) {
        this.monitor = monitor;
    }

    public List<Trial> run(List<Clip> clips, long durationMs, List<Double> noiseLevels) throws IOException {
        return run(clips, durationMs, noiseLevels, null);
    }

    public List<Trial> run(List<Clip> clips, long durationMs, List<Double> noiseLevels, Path speech) throws IOException {
        List<Trial> results = new ArrayList<>();
        Path wav = Files.createTempFile("radio-evaluation-", ".wav");
        try {
            for (double noise : noiseLevels) {
                var builder = new TestBroadcastBuilder().withBackgroundNoise(7, noise).withSpeech(speech);
                for (var clip : clips) {
                    builder.addClip(clip.itemId(), clip.wav(), clip.startMs(), clip.gain());
                }
                var broadcast = builder.build(wav, durationMs);
                var detections = new ArrayList<Detection>();
                monitor.scan(new Recording(1, wav, Instant.EPOCH), new MonitorListener() {
                    @Override public void onProgress(long processedMs) {}
                    @Override public void onDetection(Detection detection) {
                        detections.add(detection);
                    }
                });
                results.add(new Trial(noise, new EvaluationService().evaluate(broadcast, detections)));
            }
            return List.copyOf(results);
        } finally {
            Files.deleteIfExists(wav);
        }
    }
}
