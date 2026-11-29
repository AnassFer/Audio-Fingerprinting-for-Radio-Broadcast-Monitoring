package radio.model.audio;

import java.io.IOException;
import java.util.function.Consumer;
import radio.model.domain.FingerprintFrame;

public class FingerprintExtractor implements FrameExtractor {
    @Override
    public void extract(AudioSource source, Consumer<FingerprintFrame> sink) throws IOException {
        throw new UnsupportedOperationException("FingerprintExtractor is awaiting implementation");
    }
}
