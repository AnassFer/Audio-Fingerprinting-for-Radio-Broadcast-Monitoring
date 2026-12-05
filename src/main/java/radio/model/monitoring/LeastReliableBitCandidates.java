package radio.model.monitoring;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import radio.model.domain.FingerprintFrame;

public class LeastReliableBitCandidates implements CandidateGenerator {

    private final int bitsToTry;
    private final boolean tryBitPairs;

    public LeastReliableBitCandidates(int bitsToTry) {
        this(bitsToTry, false);
    }

    public LeastReliableBitCandidates(int bitsToTry, boolean tryBitPairs) {
        if (bitsToTry < 0 || bitsToTry > Integer.SIZE) {
            throw new IllegalArgumentException("bitsToTry must be between 0 and 32");
        }
        this.bitsToTry = bitsToTry;
        this.tryBitPairs = tryBitPairs;
    }

    @Override
    public Set<Integer> generate(FingerprintFrame frame) {
        int original = frame.bits();
        Set<Integer> candidates = new LinkedHashSet<>();
        candidates.add(original);

        List<Integer> selectedBits = IntStream.range(0, Integer.SIZE)
                .boxed()
                .sorted(Comparator
                        .comparingDouble((Integer bit) -> frame.reliability().get(bit))
                        .thenComparingInt(Integer::intValue))
                .limit(bitsToTry)
                .toList();

        for (int i = 0; i < selectedBits.size(); i++) {
            int variant = original ^ (1 << selectedBits.get(i));
            candidates.add(variant);
            if (tryBitPairs) {
                for (int j = i + 1; j < selectedBits.size(); j++) {
                    candidates.add(variant ^ (1 << selectedBits.get(j)));
                }
            }
        }
        return candidates;
    }
}
