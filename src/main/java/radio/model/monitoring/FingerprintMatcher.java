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
import radio.persistence.FingerprintIndex.BlockRequest;

public class FingerprintMatcher {

    private static final int BATCH_SIZE = 32;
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

        Set<BlockRequest> checkedAlignments = new HashSet<>();
        List<BlockRequest> pending = new ArrayList<>(BATCH_SIZE);
        List<VerifiedMatch> matches = new ArrayList<>();
        double bestBitErrorRate = Double.POSITIVE_INFINITY;

        for (IndexHit hit : index.lookup(positionsByCandidate.keySet())) {
            for (int position : positionsByCandidate.get(hit.bits())) {
                long referenceStart = hit.referenceFrameIndex() - position;
                if (referenceStart < 1) {
                    continue;
                }

                BlockRequest request = new BlockRequest(hit.itemId(), referenceStart);
                if (checkedAlignments.add(request)) {
                    pending.add(request);
                }
                if (pending.size() == BATCH_SIZE) {
                    bestBitErrorRate = Math.min(bestBitErrorRate,
                            verifyBatch(pending, queryWords, broadcastStart, matches));
                    pending.clear();
                }
            }
        }
        if (!pending.isEmpty()) {
            bestBitErrorRate = Math.min(bestBitErrorRate,
                    verifyBatch(pending, queryWords, broadcastStart, matches));
        }

        OptionalDouble best = Double.isFinite(bestBitErrorRate)
                ? OptionalDouble.of(bestBitErrorRate) : OptionalDouble.empty();
        return new BlockMatches(matches, best);
    }

    private double verifyBatch(List<BlockRequest> requests, int[] queryWords,
                               long broadcastStart, List<VerifiedMatch> matches) {
        List<int[]> references = index.readBlocks(requests, queryWords.length);
        double bestBitErrorRate = Double.POSITIVE_INFINITY;
        for (int i = 0; i < requests.size(); i++) {
            int[] reference = references.get(i);
            if (reference.length != queryWords.length) {
                continue;
            }
            double error = BlockVerifier.bitErrorRate(queryWords, reference);
            bestBitErrorRate = Math.min(bestBitErrorRate, error);
            if (error <= maxBitErrorRate) {
                BlockRequest request = requests.get(i);
                matches.add(new VerifiedMatch(request.itemId(), broadcastStart,
                        request.firstFrame(), queryWords.length, error));
            }
        }
        return bestBitErrorRate;
    }

    record BlockMatches(List<VerifiedMatch> matches, OptionalDouble bestBitErrorRate) {}
}
