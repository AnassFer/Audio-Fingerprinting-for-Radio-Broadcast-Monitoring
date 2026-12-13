package radio.model.monitoring;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import radio.model.domain.FingerprintFrame;
import radio.persistence.FingerprintIndex;

public class FingerprintMatcher {

    private final FingerprintIndex index;
    private final CandidateGenerator candidateGenerator;
    private final double maxBitErrorRate;

    public FingerprintMatcher(
            FingerprintIndex index,
            CandidateGenerator candidateGenerator,
            double maxBitErrorRate
    ) {
        if (!(maxBitErrorRate >= 0.0 && maxBitErrorRate <= 1.0)) {
            throw new IllegalArgumentException("Bit error rate cutoff must be between 0 and 1");
        }

        this.index = index;
        this.candidateGenerator = candidateGenerator;
        this.maxBitErrorRate = maxBitErrorRate;
    }

    public List<VerifiedMatch> match(List<FingerprintFrame> block) {
        return matchBlock(block).matches();
    }

    double maxBitErrorRate() {
        return maxBitErrorRate;
    }

    BlockMatches matchBlock(List<FingerprintFrame> block) {
        if (block.isEmpty()) {
            return new BlockMatches(List.of(), OptionalDouble.empty());
        }

        long broadcastStart = block.get(0).frameIndex();
        int[] queryWords = new int[block.size()];
        Map<Integer, List<Integer>> positionsByCandidate = new HashMap<>();

        for (int position = 0; position < queryWords.length; position++) {
            FingerprintFrame frame = block.get(position);
            if (frame.frameIndex() != broadcastStart + position) {
                throw new IllegalArgumentException("Broadcast frames must be consecutive");
            }

            queryWords[position] = frame.bits();
            for (int candidate : candidateGenerator.generate(frame)) {
                positionsByCandidate
                        .computeIfAbsent(candidate, word -> new ArrayList<>())
                        .add(position);
            }
        }

        Set<Alignment> checkedAlignments = new HashSet<>();
        List<VerifiedMatch> matches = new ArrayList<>();
        double bestBitErrorRate = Double.POSITIVE_INFINITY;

        for (IndexHit hit : index.lookup(positionsByCandidate.keySet())) {
            for (int position : positionsByCandidate.get(hit.bits())) {
                long referenceStart = hit.referenceFrameIndex() - position;
                if (referenceStart < 1) {
                    continue;
                }

                Alignment alignment = new Alignment(hit.itemId(), referenceStart);
                if (!checkedAlignments.add(alignment)) {
                    continue;
                }

                int[] referenceWords = index.readBlock(
                        hit.itemId(), referenceStart, queryWords.length);
                if (referenceWords.length != queryWords.length) {
                    continue;
                }

                double bitErrorRate = BlockVerifier.bitErrorRate(queryWords, referenceWords);
                bestBitErrorRate = Math.min(bestBitErrorRate, bitErrorRate);
                if (bitErrorRate <= maxBitErrorRate) {
                    matches.add(new VerifiedMatch(
                            hit.itemId(), broadcastStart, referenceStart,
                            queryWords.length, bitErrorRate));
                }
            }
        }

        OptionalDouble best = Double.isFinite(bestBitErrorRate)
                ? OptionalDouble.of(bestBitErrorRate) : OptionalDouble.empty();
        return new BlockMatches(matches, best);
    }

    record BlockMatches(List<VerifiedMatch> matches, OptionalDouble bestBitErrorRate) {}

    private record Alignment(long itemId, long referenceStartFrame) {}
}
