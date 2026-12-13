package radio.controller;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.LongConsumer;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.UnsupportedAudioFileException;

public class BroadcastPlayer {
    private final ReentrantLock outputLock = new ReentrantLock();

    public void play(Path wavPath, long startMs, long endMs, BooleanSupplier cancelled, DoubleSupplier volume,
                     LongConsumer onPosition)
            throws IOException, UnsupportedAudioFileException, LineUnavailableException, InterruptedException {
        outputLock.lockInterruptibly();
        try (AudioInputStream source = AudioSystem.getAudioInputStream(wavPath.toFile());
             AudioInputStream audio = decode(source)) {
            AudioInputStream interval = openInterval(audio, startMs, endMs);
            if (!cancelled.getAsBoolean()) {
                streamToOutput(interval, cancelled, volume,
                        playedMs -> onPosition.accept(startMs + Math.min(playedMs, endMs - startMs)));
            }
        } finally {
            outputLock.unlock();
        }
    }

    private static AudioInputStream decode(AudioInputStream source) {
        AudioFormat input = source.getFormat();
        var format = new AudioFormat(input.getSampleRate(), 16, input.getChannels(), true, false);
        return input.matches(format) ? source : AudioSystem.getAudioInputStream(format, source);
    }

    static AudioInputStream openInterval(AudioInputStream audio, long startMs, long endMs) throws IOException {
        if (startMs < 0 || endMs <= startMs) {
            throw new IOException("Invalid detection interval");
        }

        AudioFormat format = audio.getFormat();
        double frameRate = format.getFrameRate();
        long firstFrame = (long) Math.ceil(startMs * frameRate / 1_000.0);
        long endFrame = (long) Math.ceil(endMs * frameRate / 1_000.0);
        long frameLength = audio.getFrameLength();
        if (endFrame <= firstFrame || (frameLength != AudioSystem.NOT_SPECIFIED && endFrame > frameLength)) {
            throw new IOException("The detection interval is outside the broadcast audio");
        }

        audio.skipNBytes(Math.multiplyExact(firstFrame, format.getFrameSize()));
        return new AudioInputStream(audio, format, endFrame - firstFrame);
    }

    private static void streamToOutput(AudioInputStream interval, BooleanSupplier cancelled, DoubleSupplier volume,
                                       LongConsumer onPosition)
            throws IOException, LineUnavailableException {
        AudioFormat format = interval.getFormat();
        int bufferSize = Math.max(1, (int) format.getFrameRate() / 30) * format.getFrameSize();
        try (SourceDataLine output = AudioSystem.getSourceDataLine(format)) {
            output.open(format, bufferSize * 3);
            output.start();

            byte[] buffer = new byte[bufferSize];
            int count;
            long lastPositionMs = 0;
            while (!cancelled.getAsBoolean() && (count = interval.read(buffer)) != -1) {
                applyVolume(buffer, count, volume.getAsDouble());
                output.write(buffer, 0, count);
                long positionMs = output.getMicrosecondPosition() / 1_000;
                if (positionMs > lastPositionMs && !cancelled.getAsBoolean()) {
                    onPosition.accept(positionMs);
                    lastPositionMs = positionMs;
                }
            }
            if (!cancelled.getAsBoolean()) {
                output.drain();
            }
        }
    }

    private static void applyVolume(byte[] buffer, int count, double gain) {
        if (gain == 1.0) {
            return;
        }
        for (int offset = 0; offset < count; offset += 2) {
            short sample = (short) ((buffer[offset] & 0xff) | (buffer[offset + 1] << 8));
            int scaled = (int) Math.round(sample * gain);
            buffer[offset] = (byte) scaled;
            buffer[offset + 1] = (byte) (scaled >> 8);
        }
    }
}
