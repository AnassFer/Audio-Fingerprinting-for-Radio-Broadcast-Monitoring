package radio.persistence;

import java.util.List;
import java.util.Optional;
import radio.model.domain.ReferenceItem;
import radio.model.domain.FingerprintFrame;

public interface ReferenceRepository {
    Optional<ReferenceItem> findById(long id);
    void saveWithFingerprints(ReferenceItem item, Iterable<FingerprintFrame> frames);
    List<ReferenceItem> findAll();
}
