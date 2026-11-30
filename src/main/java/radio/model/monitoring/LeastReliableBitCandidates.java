package radio.model.monitoring;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.IntStream;
import radio.model.domain.FingerprintFrame;

public class LeastReliableBitCandidates implements CandidateGenerator {

    private final int bitsToTry;

    public LeastReliableBitCandidates(int bitsToTry) {
        if (bitsToTry < 0 || bitsToTry > Integer.SIZE) {
            throw new IllegalArgumentException("bitsToTry must be between 0 and 32");
        }
        this.bitsToTry = bitsToTry;
    }

    @Override
    public Set<Integer> generate(FingerprintFrame frame) {
        int original = frame.bits();
        Set<Integer> candidates = new LinkedHashSet<>();
        candidates.add(original);

        IntStream.range(0, Integer.SIZE)
                .boxed()
                .sorted(Comparator
                        .comparingDouble((Integer bit) -> frame.reliability().get(bit))
                        .thenComparingInt(Integer::intValue))
                .limit(bitsToTry)
                .forEach(bit -> candidates.add(original ^ (1 << bit)));

        return candidates;
    }
}