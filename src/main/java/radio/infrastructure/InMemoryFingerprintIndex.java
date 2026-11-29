package radio.infrastructure;

import java.util.*;
import radio.persistence.FingerprintIndex;
import radio.model.monitoring.IndexHit;

public final class InMemoryFingerprintIndex implements FingerprintIndex {
    private final Map<Long, int[]> items = new LinkedHashMap<>();

    public void put(long itemId, int... frames) {
        items.put(itemId, frames.clone());
    }

    @Override
    public List<IndexHit> lookup(Set<Integer> values) {
        List<IndexHit> hits = new ArrayList<>();
        items.forEach((id, frames) -> {
            for (int i = 0; i < frames.length; i++)
                if (values.contains(frames[i]))
                    hits.add(new IndexHit(frames[i], id, i + 1L));
        });
        return hits;
    }

    @Override
    public int[] readBlock(long itemId, long firstFrame, int count) {
        if (firstFrame < 1 || count < 0) throw new IllegalArgumentException();
        int[] frames = items.get(itemId);
        if (frames == null || firstFrame > frames.length) return new int[0];
        int start = (int)(firstFrame - 1);
        return Arrays.copyOfRange(frames, start, start + Math.min(count, frames.length - start));
    }
}
