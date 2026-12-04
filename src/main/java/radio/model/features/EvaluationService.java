package radio.model.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.OptionalDouble;

import radio.model.domain.Detection;
import radio.model.features.TestBroadcast.ExpectedPlay;

public class EvaluationService {
    private final long toleranceMs;

    public EvaluationService() {
        this(2_000);
    }

    public EvaluationService(long toleranceMs) {
        if (toleranceMs < 0) {
            throw new IllegalArgumentException("Timing tolerance must be nonnegative");
        }
        this.toleranceMs = toleranceMs;
    }

    public EvaluationResult evaluate(TestBroadcast broadcast, List<Detection> detections) {
        return evaluate(broadcast.expectedPlays(), detections);
    }

    public EvaluationResult evaluate(List<ExpectedPlay> expectedPlays, List<Detection> detections) {
        List<ExpectedPlay> plays = List.copyOf(expectedPlays);
        List<Detection> observed = List.copyOf(detections);
        List<List<MatchCandidate>> candidatesByDetection = new ArrayList<>(observed.size());
        List<Integer> detectionOrder = new ArrayList<>();

        for (int index = 0; index < observed.size(); index++) {
            List<MatchCandidate> candidates = findCandidates(observed.get(index), plays);
            candidatesByDetection.add(candidates);
            if (!candidates.isEmpty()) {
                detectionOrder.add(index);
            }
        }
        detectionOrder.sort(Comparator.comparingDouble(index -> candidatesByDetection.get(index).getFirst().errorMs()));

        int[] detectionByPlay = new int[plays.size()];
        Arrays.fill(detectionByPlay, -1);
        for (int detectionIndex : detectionOrder) {
            assign(detectionIndex, candidatesByDetection, detectionByPlay, new boolean[plays.size()]);
        }

        int matched = 0;
        double totalErrorMs = 0;
        for (int index = 0; index < detectionByPlay.length; index++) {
            int detectionIndex = detectionByPlay[index];
            if (detectionIndex >= 0) {
                ExpectedPlay play = plays.get(index);
                Detection detection = observed.get(detectionIndex);
                totalErrorMs += Math.abs(detection.startMs() - play.startMs())
                        + (double) Math.abs(detection.endMs() - play.endMs());
                matched++;
            }
        }

        OptionalDouble timingError = matched == 0
                ? OptionalDouble.empty()
                : OptionalDouble.of(totalErrorMs / (2.0 * matched));
        return new EvaluationResult(matched, observed.size() - matched, plays.size() - matched, timingError);
    }

    private List<MatchCandidate> findCandidates(Detection detection, List<ExpectedPlay> plays) {
        List<MatchCandidate> candidates = new ArrayList<>();
        if (detection.startMs() < 0 || detection.endMs() <= detection.startMs()) {
            return candidates;
        }

        for (int index = 0; index < plays.size(); index++) {
            ExpectedPlay play = plays.get(index);
            if (play.itemId() != detection.itemId()) {
                continue;
            }
            long startError = Math.abs(detection.startMs() - play.startMs());
            long endError = Math.abs(detection.endMs() - play.endMs());
            if (startError <= toleranceMs && endError <= toleranceMs) {
                candidates.add(new MatchCandidate(index, startError + (double) endError));
            }
        }
        candidates.sort(Comparator.comparingDouble(MatchCandidate::errorMs));
        return candidates;
    }

    private static boolean assign(int detectionIndex, List<List<MatchCandidate>> candidatesByDetection,
                                  int[] detectionByPlay, boolean[] visitedPlays) {
        List<MatchCandidate> candidates = candidatesByDetection.get(detectionIndex);
        for (MatchCandidate candidate : candidates) {
            int playIndex = candidate.playIndex();
            if (!visitedPlays[playIndex] && detectionByPlay[playIndex] < 0) {
                detectionByPlay[playIndex] = detectionIndex;
                return true;
            }
        }

        for (MatchCandidate candidate : candidates) {
            int playIndex = candidate.playIndex();
            if (visitedPlays[playIndex]) {
                continue;
            }
            visitedPlays[playIndex] = true;

            int previous = detectionByPlay[playIndex];
            if (assign(previous, candidatesByDetection, detectionByPlay, visitedPlays)) {
                detectionByPlay[playIndex] = detectionIndex;
                return true;
            }
        }
        return false;
    }

    private record MatchCandidate(int playIndex, double errorMs) {
    }
}
