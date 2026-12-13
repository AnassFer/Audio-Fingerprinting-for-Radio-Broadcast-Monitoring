package radio.model.audio;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

public class WavAudioSource implements AudioSource, Closeable {
    private static final int READ_BUFFER_BYTES = 16 * 1024;

    private final AudioInputStream stream;
    private final ByteBuffer buffer;
    private final int sampleRate;
    private final int channels;
    private final int frameSize;

    public WavAudioSource(Path path) throws IOException {
        stream = openDecodedStream(path);
        AudioFormat format = stream.getFormat();
        sampleRate = Math.round(format.getSampleRate());
        channels = format.getChannels();
        frameSize = format.getFrameSize();

        int bufferFrames = Math.max(1, READ_BUFFER_BYTES / frameSize);
        buffer = ByteBuffer.allocate(bufferFrames * frameSize).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static AudioInputStream openDecodedStream(Path path) throws IOException {
        AudioInputStream input;
        try {
            input = AudioSystem.getAudioInputStream(path.toFile());
        } catch (UnsupportedAudioFileException e) {
            throw new IOException("Unsupported WAV file: " + path, e);
        }

        try {
            AudioFormat format = input.getFormat();
            int sampleRate = Math.round(format.getSampleRate());
            int channels = format.getChannels();
            if (sampleRate <= 0 || channels <= 0) {
                throw new IllegalArgumentException("Invalid sample rate or channel count");
            }

            AudioFormat decodedFormat = new AudioFormat(AudioFormat.Encoding.PCM_FLOAT,
                    sampleRate, Float.SIZE, channels, channels * Float.BYTES, sampleRate, false);
            return AudioSystem.getAudioInputStream(decodedFormat, input);
        } catch (IllegalArgumentException e) {
            try (input) {
                throw new IOException("Could not decode WAV file: " + path, e);
            }
        }
    }

    @Override
    public int sampleRate() {
        return sampleRate;
    }

    public long durationMs() throws IOException {
        long frames = stream.getFrameLength();
        if (frames < 0) {
            throw new IOException("Could not determine the WAV duration.");
        }
        return (long) (frames * 1_000.0 / sampleRate);
    }

    @Override
    public int readSamples(double[] destination) throws IOException {
        int written = 0;
        while (written < destination.length) {
            int framesToRead = Math.min(destination.length - written, buffer.capacity() / frameSize);
            int bytesRead = stream.read(buffer.array(), 0, framesToRead * frameSize);
            if (bytesRead < 0) {
                return written == 0 ? -1 : written;
            }
            if (bytesRead == 0) {
                throw new IOException("No samples returned");
            }

            buffer.rewind();
            int framesRead = bytesRead / frameSize;
            for (int frame = 0; frame < framesRead; frame++) {
                double sum = 0;
                for (int channel = 0; channel < channels; channel++) {
                    sum += buffer.getFloat();
                }
                destination[written++] = sum / channels;
            }
        }
        return written;
    }

    @Override
    public void close() throws IOException {
        stream.close();
    }
}
