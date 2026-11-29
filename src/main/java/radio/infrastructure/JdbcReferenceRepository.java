package radio.infrastructure;

import java.util.Optional;
import radio.model.domain.ReferenceItem;
import radio.model.domain.FingerprintFrame;
import radio.persistence.ReferenceRepository;

public class JdbcReferenceRepository implements ReferenceRepository {
    @Override
    public Optional<ReferenceItem> findById(long id) {
        throw new UnsupportedOperationException("JdbcReferenceRepository is awaiting implementation");
    }

    @Override
    public void saveWithFingerprints(ReferenceItem item, Iterable<FingerprintFrame> frames) {
        throw new UnsupportedOperationException("JdbcReferenceRepository is awaiting implementation");
    }
}
