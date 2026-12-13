package radio.model.audio;

import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.TargetDataLine;

public class MicrophoneAudioSource implements AudioSource, Closeable {
    private static final AudioFormat CAPTURE_FORMAT = new AudioFormat(44_100, 16, 1, true, false);

    private final AudioInputStream stream;
    private final ByteBuffer buffer = ByteBuffer.allocate(4_096).order(ByteOrder.LITTLE_ENDIAN);
    private volatile boolean closed;

    public MicrophoneAudioSource() throws IOException {
        this(openMicrophone());
    }

    MicrophoneAudioSource(AudioInputStream stream) {
        this.stream = stream;
    }

    private static AudioInputStream openMicrophone() throws IOException {
        TargetDataLine microphone = null;
        try {
            microphone = AudioSystem.getTargetDataLine(CAPTURE_FORMAT);
            microphone.open(CAPTURE_FORMAT);
            microphone.start();
            return new AudioInputStream(microphone);
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException e) {
            if (microphone != null) {
                microphone.close();
            }
            throw new IOException("Could not open the microphone", e);
        }
    }

    @Override
    public int sampleRate() {
        return Math.round(stream.getFormat().getSampleRate());
    }

    @Override
    public int readSamples(double[] destination) throws IOException {
        if (destination.length == 0) {
            return 0;
        }
        if (closed) {
            return -1;
        }

        int samplesToRead = Math.min(destination.length, buffer.capacity() / Short.BYTES);
        int bytesRead = stream.read(buffer.array(), 0, samplesToRead * Short.BYTES);
        if (bytesRead < 0 || (bytesRead == 0 && closed)) {
            return -1;
        }
        if (bytesRead == 0) {
            throw new IOException("No samples returned");
        }

        buffer.rewind();
        int samplesRead = bytesRead / Short.BYTES;
        for (int i = 0; i < samplesRead; i++) {
            destination[i] = buffer.getShort() / 32_768.0;
        }
        return samplesRead;
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        stream.close();
    }
}
