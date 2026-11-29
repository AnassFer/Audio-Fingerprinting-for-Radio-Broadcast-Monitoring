package radio.persistence;

import java.util.List;
import java.util.Set;
import radio.model.monitoring.IndexHit;

public interface FingerprintIndex {
    List<IndexHit> lookup(Set<Integer> values);
    int[] readBlock(long itemId, long firstFrame, int count);
}
