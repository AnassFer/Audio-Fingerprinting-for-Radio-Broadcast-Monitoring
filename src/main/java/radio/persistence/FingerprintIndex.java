package radio.persistence;

import java.util.List;
import java.util.Set;
import radio.model.monitoring.IndexHit;

public interface FingerprintIndex {
    List<IndexHit> lookup(Set<Integer> values);
    int[] readBlock(long itemId, long firstFrame, int count);

    record BlockRequest(long itemId, long firstFrame) {
        public BlockRequest {
            if (firstFrame < 1) throw new IllegalArgumentException("firstFrame must be positive");
        }
    }

    /** One result per request, in input order, with the same truncation as readBlock. */
    default List<int[]> readBlocks(List<BlockRequest> requests, int count) {
        if (count < 0) throw new IllegalArgumentException("Negative frame count");
        return requests.stream()
                .map(request -> readBlock(request.itemId(), request.firstFrame(), count))
                .toList();
    }
}
