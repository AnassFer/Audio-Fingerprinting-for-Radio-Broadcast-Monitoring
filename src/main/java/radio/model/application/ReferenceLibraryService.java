package radio.model.application;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import radio.model.audio.FrameExtractor;
import radio.model.audio.WavAudioSource;
import radio.model.domain.ContentType;
import radio.model.domain.FingerprintFrame;
import radio.model.domain.ReferenceItem;
import radio.persistence.ReferenceRepository;

public class ReferenceLibraryService {
    private final FrameExtractor extractor;
    private final ReferenceRepository references;

    public ReferenceLibraryService(FrameExtractor extractor, ReferenceRepository references) {
        this.extractor = extractor;
        this.references = references;
    }

    public List<ReferenceItem> findAll() {
        return references.findAll();
    }

    public ReferenceItem importWav(Path wav, String title, ContentType type, String owner) throws IOException {
        List<FingerprintFrame> frames = new ArrayList<>();
        long durationMs;
        try (var source = new WavAudioSource(wav)) {
            durationMs = source.durationMs();
            extractor.extract(source, frames::add);
        }
        if (frames.isEmpty()) {
            throw new IOException("The WAV file is too short to fingerprint.");
        }

        long id = ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE);
        var item = new ReferenceItem(id, title, type, owner, durationMs);
        references.saveWithFingerprints(item, frames);
        return item;
    }
}
