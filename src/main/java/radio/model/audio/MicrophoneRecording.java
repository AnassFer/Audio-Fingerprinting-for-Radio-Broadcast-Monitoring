package radio.model.audio;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;

public final class MicrophoneRecording implements AudioSource, java.io.Closeable {
    private final RandomAccessFile reader;
    private final int rate;
    private final AudioSource microphone;
    private final Thread capture;
    private final ByteBuffer samples = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN);
    private long available;
    private long consumed;
    private boolean finished;
    private volatile boolean closed;
    private IOException failure;

    public MicrophoneRecording(Path path, AudioSource microphone, BooleanSupplier stop) throws IOException {
        rate = microphone.sampleRate();
        this.microphone = microphone;
        reader = new RandomAccessFile(path.toFile(), "r");
        reader.seek(44);
        capture = Thread.startVirtualThread(() -> record(path, microphone, stop));
    }

    private void record(Path path, AudioSource microphone, BooleanSupplier stop) {
        try (var out = new RandomAccessFile(path.toFile(), "rw")) {
            out.setLength(0);
            out.write(header(0));
            var buffer = ByteBuffer.allocate(4096).order(ByteOrder.LITTLE_ENDIAN);
            var input = new double[buffer.capacity() / 2];
            while (!closed && !stop.getAsBoolean()) {
                int count;
                try {
                    count = microphone.readSamples(input);
                } catch (IOException error) {
                    if (closed || stop.getAsBoolean()) {
                        break;
                    }
                    throw error;
                }
                if (count < 0) {
                    break;
                }
                if ((available + count) * 2 > 0xffffffffL - 36) {
                    throw new IOException("Microphone recording exceeds the WAV file size limit.");
                }
                buffer.clear();
                for (int i = 0; i < count; i++) {
                    buffer.putShort((short) Math.clamp(Math.round(input[i] * 32768), Short.MIN_VALUE, Short.MAX_VALUE));
                }
                out.write(buffer.array(), 0, count * 2);
                synchronized (this) {
                    available += count;
                    notifyAll();
                }
            }
            out.seek(0);
            out.write(header(available));
        } catch (Exception error) {
            synchronized (this) {
                failure = new IOException("Microphone capture failed.", error);
            }
        } finally {
            synchronized (this) {
                finished = true;
                notifyAll();
            }
        }
    }

    private byte[] header(long count) {
        int bytes = (int) (count * 2);
        var h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        var ascii = java.nio.charset.StandardCharsets.US_ASCII;
        h.put("RIFF".getBytes(ascii)).putInt(36 + bytes).put("WAVEfmt ".getBytes(ascii));
        h.putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2);
        h.putShort((short) 2).putShort((short) 16).put("data".getBytes(ascii)).putInt(bytes);
        return h.array();
    }

    @Override public int sampleRate() {
        return rate;
    }

    public synchronized long durationMs() {
        return available * 1000 / rate;
    }

    @Override public synchronized int readSamples(double[] destination) throws IOException {
        if (destination.length == 0) {
            return 0;
        }
        while (consumed == available && !finished) {
            try {
                wait();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new IOException("Microphone monitoring interrupted.", error);
            }
        }
        if (failure != null) {
            throw failure;
        }
        int count = (int) Math.min(Math.min(samples.capacity() / 2, destination.length), available - consumed);
        if (count == 0) {
            return -1;
        }
        reader.readFully(samples.array(), 0, count * 2);
        samples.rewind();
        for (int i = 0; i < count; i++) {
            destination[i] = samples.getShort() / 32768.0;
        }
        consumed += count;
        return count;
    }

    @Override public void close() throws IOException {
        closed = true;
        try {
            microphone.close();
            capture.join();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("Capture interrupted.", error);
        } finally {
            reader.close();
        }
    }
}
