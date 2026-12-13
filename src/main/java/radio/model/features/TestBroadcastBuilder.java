package radio.model.features;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

import radio.model.features.TestBroadcast.ExpectedPlay;

public class TestBroadcastBuilder {
    private static final int SAMPLE_RATE = 8_000;
    private static final int BYTES_PER_MS = SAMPLE_RATE / 1_000 * Short.BYTES;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, Short.SIZE, 1, true, false);

    private final List<ClipPlacement> placements = new ArrayList<>();
    private long noiseSeed;
    private int noisePeak;
    private Path speech;

    public TestBroadcastBuilder withSpeech(Path wav) {
        speech = wav;
        return this;
    }

    public TestBroadcastBuilder addClip(long itemId, Path wavPath, long startMs) {
        return addClip(itemId, wavPath, startMs, 1.0);
    }

    public TestBroadcastBuilder addClip(long itemId, Path wavPath, long startMs, double gain) {
        if (startMs < 0) {
            throw new IllegalArgumentException("Clip start must be nonnegative");
        }
        if (!Double.isFinite(gain) || gain < 0) {
            throw new IllegalArgumentException("Clip gain must be finite and nonnegative");
        }
        placements.add(new ClipPlacement(itemId, Objects.requireNonNull(wavPath, "wavPath"), startMs, gain));
        return this;
    }

    public TestBroadcastBuilder withBackgroundNoise(long seed, double amplitude) {
        if (!(amplitude >= 0 && amplitude <= 1)) {
            throw new IllegalArgumentException("Noise amplitude must be between 0 and 1");
        }
        noiseSeed = seed;
        noisePeak = (int) Math.round(amplitude * Short.MAX_VALUE);
        return this;
    }

    public TestBroadcast build(Path output, long durationMs) throws IOException {
        if (durationMs <= 0 || durationMs > Integer.MAX_VALUE / BYTES_PER_MS) {
            throw new IllegalArgumentException("Broadcast duration is out of range");
        }

        byte[] audio = new byte[(int) durationMs * BYTES_PER_MS];
        ByteBuffer broadcast = ByteBuffer.wrap(audio).order(ByteOrder.LITTLE_ENDIAN);
        addBackgroundNoise(broadcast);
        if (speech != null) {
            byte[] bed = readClip(speech);
            for (long offset = 0; offset < audio.length; offset += bed.length) {
                mix(broadcast, bed, (int) offset, 0.25);
            }
        }
        List<ExpectedPlay> expectedPlays = new ArrayList<>();

        for (ClipPlacement placement : placements) {
            if (placement.startMs() >= durationMs) {
                throw new IllegalArgumentException("Clip starts outside the broadcast: " + placement.wavPath());
            }

            byte[] clip = readClip(placement.wavPath());
            int offset = (int) placement.startMs() * BYTES_PER_MS;
            if (clip.length > audio.length - offset) {
                throw new IllegalArgumentException("Clip extends past the broadcast: " + placement.wavPath());
            }

            mix(broadcast, clip, offset, placement.gain());
            long endMs = placement.startMs() + (clip.length + BYTES_PER_MS - 1L) / BYTES_PER_MS;
            expectedPlays.add(new ExpectedPlay(placement.itemId(), placement.startMs(), endMs));
        }

        expectedPlays.sort(Comparator.comparingLong(ExpectedPlay::startMs));
        try (var stream = new AudioInputStream(new ByteArrayInputStream(audio), FORMAT, audio.length / Short.BYTES)) {
            AudioSystem.write(stream, AudioFileFormat.Type.WAVE, output.toFile());
        }
        return new TestBroadcast(output, expectedPlays);
    }

    private static byte[] readClip(Path path) throws IOException {
        try (AudioInputStream input = AudioSystem.getAudioInputStream(path.toFile());
             AudioInputStream decoded = AudioSystem.getAudioInputStream(FORMAT, input)) {
            byte[] samples = decoded.readAllBytes();
            if (samples.length == 0) {
                throw new IOException("WAV clip contains no audio: " + path);
            }
            return samples;
        } catch (UnsupportedAudioFileException | IllegalArgumentException exception) {
            throw new IOException("Could not decode WAV clip: " + path, exception);
        }
    }

    private void addBackgroundNoise(ByteBuffer broadcast) {
        if (noisePeak == 0) {
            return;
        }

        Random random = new Random(noiseSeed);
        for (int offset = 0; offset < broadcast.capacity(); offset += Short.BYTES) {
            broadcast.putShort(offset, (short) random.nextInt(-noisePeak, noisePeak + 1));
        }
    }

    private static void mix(ByteBuffer broadcast, byte[] clip, int offset, double gain) {
        ByteBuffer samples = ByteBuffer.wrap(clip).order(ByteOrder.LITTLE_ENDIAN);
        for (int position = offset; samples.hasRemaining() && position < broadcast.capacity(); position += Short.BYTES) {
            long sum = Math.round(broadcast.getShort(position) + samples.getShort() * gain);
            broadcast.putShort(position, (short) Math.clamp(sum, Short.MIN_VALUE, Short.MAX_VALUE));
        }
    }

    private record ClipPlacement(long itemId, Path wavPath, long startMs, double gain) {
    }
}
