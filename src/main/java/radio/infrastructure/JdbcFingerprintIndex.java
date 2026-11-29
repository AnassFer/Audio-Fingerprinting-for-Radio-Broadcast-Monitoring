package radio.infrastructure;

import java.util.List;
import java.util.Set;
import radio.model.monitoring.IndexHit;
import radio.persistence.FingerprintIndex;

public class JdbcFingerprintIndex implements FingerprintIndex {
    @Override
    public List<IndexHit> lookup(Set<Integer> values) {
        throw new UnsupportedOperationException("JdbcFingerprintIndex is awaiting implementation");
    }

    @Override
    public int[] readBlock(long itemId, long firstFrame, int count) {
        throw new UnsupportedOperationException("JdbcFingerprintIndex is awaiting implementation");
    }
}
