package radio.model.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import radio.model.domain.FingerprintFrame;

public class RepeatDiscoveryService {

    private static final int SEED_LENGTH = 2;
    private static final int MAX_SEED_OCCURRENCES = 256;
    private static final int MAX_GAP_FRAMES = 8;
    private static final double MAX_MISMATCH_FRACTION = 0.125;

    private final int minimumFrames;
    private final int maxDifferingBits;

    public RepeatDiscoveryService(int minimumFrames, double maxFrameBitErrorRate) {
        if (minimumFrames < SEED_LENGTH) {
            throw new IllegalArgumentException("A repeat must contain at least two frames");
        }
        if (!(maxFrameBitErrorRate >= 0.0 && maxFrameBitErrorRate <= 1.0)) {
            throw new IllegalArgumentException("Bit error rate must be between 0 and 1");
        }
        this.minimumFrames = minimumFrames;
        this.maxDifferingBits = (int) (Integer.SIZE * maxFrameBitErrorRate);
    }

    public List<RepeatGroup> discover(List<FingerprintFrame> frames, List<TimeInterval> knownIntervals) {
        if (frames.size() / 2 < minimumFrames) {
            return List.of();
        }

        long firstFrame = frames.getFirst().frameIndex();
        if (firstFrame > Long.MAX_VALUE / FingerprintFrame.HOP_MS - frames.size()) {
            throw new IllegalArgumentException("Frame times are too large");
        }

        int[] words = new int[frames.size()];
        int position = 0;
        for (FingerprintFrame frame : frames) {
            if (frame.frameIndex() != firstFrame + position) {
                throw new IllegalArgumentException("Broadcast frames must be consecutive");
            }
            words[position++] = frame.bits();
        }

        boolean[] excluded = excludedFrames(words.length, firstFrame, knownIntervals);
        Map<Long, List<Integer>> seeds = indexSeeds(words, excluded);
        Map<Integer, Integer> coveredUntil = new HashMap<>();
        Map<TimeInterval, Set<TimeInterval>> related = new LinkedHashMap<>();

        for (int left = 0; left < words.length - 1; left++) {
            if (!canStartSeed(words, excluded, left)) {
                continue;
            }
            List<Integer> positions = seeds.get(seedWord(words, left));
            if (positions.size() > MAX_SEED_OCCURRENCES) {
                continue;
            }
            for (int right : positions) {
                int offset = right - left;
                if (offset < minimumFrames || left < coveredUntil.getOrDefault(offset, 0)) {
                    continue;
                }
                FrameRun run = extendSeed(words, excluded, left, right);
                if (!isLongEnough(words, run, offset)) {
                    continue;
                }

                coveredUntil.put(offset, run.end());
                TimeInterval first = toInterval(firstFrame, run.start(), run.end());
                TimeInterval second = toInterval(firstFrame, run.start() + offset, run.end() + offset);
                related.computeIfAbsent(first, key -> new LinkedHashSet<>()).add(second);
                related.computeIfAbsent(second, key -> new LinkedHashSet<>()).add(first);
            }
        }
        return groupIntervals(related);
    }

    private boolean[] excludedFrames(int length, long firstFrame, List<TimeInterval> knownIntervals) {
        boolean[] excluded = new boolean[length];
        for (TimeInterval interval : knownIntervals) {
            long start = interval.startMs() / FingerprintFrame.HOP_MS - firstFrame;
            long end = (interval.endMs() - 1) / FingerprintFrame.HOP_MS + 1 - firstFrame;
            int from = (int) Math.max(0, Math.min(length, start));
            int to = (int) Math.max(0, Math.min(length, end));
            Arrays.fill(excluded, from, to, true);
        }
        return excluded;
    }

    private Map<Long, List<Integer>> indexSeeds(int[] words, boolean[] excluded) {
        Map<Long, List<Integer>> seeds = new HashMap<>();
        for (int position = 0; position < words.length - 1; position++) {
            if (canStartSeed(words, excluded, position)) {
                List<Integer> positions = seeds.computeIfAbsent(seedWord(words, position), key -> new ArrayList<>());
                if (positions.size() <= MAX_SEED_OCCURRENCES) {
                    positions.add(position);
                }
            }
        }
        return seeds;
    }

    private boolean canStartSeed(int[] words, boolean[] excluded, int position) {
        return !excluded[position] && !excluded[position + 1] && words[position] != words[position + 1];
    }

    private long seedWord(int[] words, int position) {
        return ((long) words[position] << Integer.SIZE) | Integer.toUnsignedLong(words[position + 1]);
    }

    private FrameRun extendSeed(int[] words, boolean[] excluded, int left, int right) {
        int offset = right - left;
        int start = extend(words, excluded, offset, left, Math.max(0, left + SEED_LENGTH - offset), -1);
        int last = Math.min(words.length - offset, start + offset) - 1;
        int end = extend(words, excluded, offset, left + SEED_LENGTH - 1, last, 1) + 1;
        while (words[start] == 0 && words[start + offset] == 0) {
            start++;
        }
        while (words[end - 1] == 0 && words[end - 1 + offset] == 0) {
            end--;
        }
        return new FrameRun(start, end);
    }

    private int extend(int[] words, boolean[] excluded, int offset, int frame, int limit, int direction) {
        int lastMatch = frame;
        int gap = 0;
        int allowedGap = Math.min(MAX_GAP_FRAMES, (int) (minimumFrames * MAX_MISMATCH_FRACTION));
        while (frame != limit) {
            frame += direction;
            if (excluded[frame] || excluded[frame + offset]) {
                break;
            }
            if (similar(words, frame, frame + offset)) {
                lastMatch = frame;
                gap = 0;
            } else if (++gap > allowedGap) {
                break;
            }
        }
        return lastMatch;
    }

    private boolean isLongEnough(int[] words, FrameRun run, int offset) {
        int length = run.end() - run.start();
        if (length < minimumFrames) {
            return false;
        }
        int matchingFrames = 0;
        for (int frame = run.start(); frame < run.end(); frame++) {
            if (similar(words, frame, frame + offset)) {
                matchingFrames++;
            }
        }
        return matchingFrames >= minimumFrames && length - matchingFrames <= length * MAX_MISMATCH_FRACTION;
    }

    private boolean similar(int[] words, int left, int right) {
        return Integer.bitCount(words[left] ^ words[right]) <= maxDifferingBits;
    }

    private TimeInterval toInterval(long firstFrame, int start, int end) {
        return new TimeInterval((firstFrame + start) * FingerprintFrame.HOP_MS,
                (firstFrame + end) * FingerprintFrame.HOP_MS);
    }

    private List<RepeatGroup> groupIntervals(Map<TimeInterval, Set<TimeInterval>> related) {
        List<RepeatGroup> groups = new ArrayList<>();
        Set<TimeInterval> visited = new HashSet<>();
        for (TimeInterval first : related.keySet()) {
            if (!visited.add(first)) {
                continue;
            }

            List<TimeInterval> component = new ArrayList<>();
            component.add(first);
            for (int i = 0; i < component.size(); i++) {
                for (TimeInterval interval : related.get(component.get(i))) {
                    if (visited.add(interval)) {
                        component.add(interval);
                    }
                }
            }

            component.sort(Comparator.comparingLong(TimeInterval::startMs));
            List<TimeInterval> occurrences = new ArrayList<>();
            for (TimeInterval interval : component) {
                if (occurrences.isEmpty() || interval.startMs() >= occurrences.getLast().endMs()) {
                    occurrences.add(interval);
                }
            }
            if (occurrences.size() >= 2) {
                groups.add(new RepeatGroup(occurrences));
            }
        }
        return List.copyOf(groups);
    }

    private record FrameRun(int start, int end) {}
}
