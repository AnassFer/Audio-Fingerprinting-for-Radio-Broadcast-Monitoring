package radio.model.features;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import radio.model.application.RadioMonitoringFacade;
import radio.model.audio.WavAudioSource;
import radio.model.domain.Detection;

import static org.junit.jupiter.api.Assertions.*;

class NoiseEvaluationTest {
    @Test
    void comparesScansWithOnlyThePlantedPlaysAtEachNoiseLevel(@TempDir Path folder) throws Exception {
        var clip = new TestBroadcastBuilder().withBackgroundNoise(7, 0.1)
                .build(folder.resolve("clip.wav"), 1000);
        var monitor = new RadioMonitoringFacade((recording, audio, listener) -> {
            assertEquals(8000, audio.sampleRate());
            listener.onDetection(new Detection(recording.id(), 4, 1000, 2000, 1));
            listener.onDetection(new Detection(recording.id(), 5, 2000, 3000, 1));
        }, recording -> new WavAudioSource(recording.audioPath()));
        var placements = List.of(new NoiseEvaluation.Clip(4, clip.audioPath(), 1000, 1),
                new NoiseEvaluation.Clip(4, clip.audioPath(), 4000, 0.75));
        var trials = new NoiseEvaluation(monitor).run(placements, 6000, List.of(0.0, 0.08), clip.audioPath());
        assertEquals(List.of(0.0, 0.08), trials.stream().map(NoiseEvaluation.Trial::noise).toList());
        for (var trial : trials) {
            assertEquals(1, trial.metrics().truePositives());
            assertEquals(1, trial.metrics().falsePositives());
            assertEquals(1, trial.metrics().falseNegatives());
            assertEquals(0.0, trial.metrics().meanAbsoluteTimingErrorMs().orElseThrow());
        }
    }
}
