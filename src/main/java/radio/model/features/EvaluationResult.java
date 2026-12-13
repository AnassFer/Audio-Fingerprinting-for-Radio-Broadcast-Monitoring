package radio.model.features;

import java.util.OptionalDouble;

public record EvaluationResult(int truePositives, int falsePositives, int falseNegatives,
                               OptionalDouble meanAbsoluteTimingErrorMs) {
    public double precision() {
        return ratio(truePositives, (long) truePositives + falsePositives);
    }

    public double recall() {
        return ratio(truePositives, (long) truePositives + falseNegatives);
    }

    public double f1() {
        long matched = 2L * truePositives;
        return ratio(matched, matched + falsePositives + falseNegatives);
    }

    private static double ratio(long numerator, long denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }
}
