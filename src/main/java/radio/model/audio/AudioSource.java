package radio.model.audio;

import java.io.IOException;

public interface AudioSource {
    int sampleRate();
    int readSamples(double[] destination) throws IOException;
    void close() throws IOException;
}
