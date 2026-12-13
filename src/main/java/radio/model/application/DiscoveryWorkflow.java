package radio.model.application;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.sound.sampled.*;
import radio.model.audio.FingerprintExtractor;
import radio.model.audio.WavAudioSource;
import radio.model.domain.*;
import radio.model.features.*;

public class DiscoveryWorkflow {
    public record Result(List<RepeatGroup> groups, double[][] similarity) {}
    private final ReferenceLibraryService library;

    public DiscoveryWorkflow(ReferenceLibraryService library) {
        this.library = library;
    }

    public Result discover(Path wav, List<TimeInterval> known) throws IOException {
        var frames = new ArrayList<FingerprintFrame>();
        long duration;
        try (var audio = new WavAudioSource(wav)) {
            duration = audio.durationMs();
            new FingerprintExtractor().extract(audio, frames::add);
        }
        var groups = new RepeatDiscoveryService(64, 0.24).discover(frames, known);
        return new Result(groups, similarity(frames, duration));
    }

    private double[][] similarity(List<FingerprintFrame> frames, long durationMs) {
        int bins = Math.min(80, frames.size());
        double[][] grid = new double[bins][bins];
        for (int row = 0; row < bins; row++) {
            int first = (int) (row * durationMs / bins / FingerprintFrame.HOP_MS);
            for (int col = 0; col <= row; col++) {
                int second = (int) (col * durationMs / bins / FingerprintFrame.HOP_MS);
                int length = Math.min(16, frames.size() - first);
                int mismatches = 0;
                for (int k = 0; k < length; k++) {
                    mismatches += Integer.bitCount(frames.get(first + k).bits() ^ frames.get(second + k).bits());
                }
                double agreement = length > 0 ? 1 - mismatches / (32.0 * length) : 0;
                grid[row][col] = agreement;
                grid[col][row] = agreement;
            }
        }
        return grid;
    }

    public ReferenceItem importInterval(Path wav, TimeInterval interval, String title, ContentType type,
                                        String owner) throws IOException {
        Path clip = Files.createTempFile("radio-repeat-", ".wav");
        try {
            try (var input = AudioSystem.getAudioInputStream(wav.toFile())) {
                var format = input.getFormat();
                var pcm = new AudioFormat(format.getSampleRate(), 16, format.getChannels(), true, false);
                try (var decoded = AudioSystem.getAudioInputStream(pcm, input)) {
                    long start = Math.round(interval.startMs() * (double) pcm.getFrameRate() / 1000);
                    long end = Math.round(interval.endMs() * (double) pcm.getFrameRate() / 1000);
                    decoded.skipNBytes(start * pcm.getFrameSize());
                    try (var section = new AudioInputStream(decoded, pcm, end - start)) {
                        AudioSystem.write(section, AudioFileFormat.Type.WAVE, clip.toFile());
                    }
                }
            } catch (UnsupportedAudioFileException error) {
                throw new IOException("Could not read the broadcast.", error);
            }
            return library.importWav(clip, title, type, owner);
        } finally {
            Files.deleteIfExists(clip);
        }
    }
}
