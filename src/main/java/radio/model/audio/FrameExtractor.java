package radio.model.audio;

import java.io.IOException;
import java.util.function.Consumer;
import radio.model.domain.FingerprintFrame;

public interface FrameExtractor {
    void extract(AudioSource source, Consumer<FingerprintFrame> sink) throws IOException;
}
