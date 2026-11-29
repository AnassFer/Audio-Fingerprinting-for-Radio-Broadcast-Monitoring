package radio.model.audio;

import java.io.IOException;

public class WavAudioSource implements AudioSource {
    @Override
    public int sampleRate() {
        throw new UnsupportedOperationException("WavAudioSource is awaiting implementation");
    }

    @Override
    public int readSamples(double[] destination) throws IOException {
        throw new UnsupportedOperationException("WavAudioSource is awaiting implementation");
    }

    @Override
    public void close() throws IOException {
        throw new UnsupportedOperationException("WavAudioSource is awaiting implementation");
    }
}
