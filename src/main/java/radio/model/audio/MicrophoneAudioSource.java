package radio.model.audio;

import java.io.IOException;

public class MicrophoneAudioSource implements AudioSource {
    @Override
    public int sampleRate() {
        throw new UnsupportedOperationException("MicrophoneAudioSource is awaiting implementation");
    }

    @Override
    public int readSamples(double[] destination) throws IOException {
        throw new UnsupportedOperationException("MicrophoneAudioSource is awaiting implementation");
    }

    @Override
    public void close() throws IOException {
        throw new UnsupportedOperationException("MicrophoneAudioSource is awaiting implementation");
    }
}
