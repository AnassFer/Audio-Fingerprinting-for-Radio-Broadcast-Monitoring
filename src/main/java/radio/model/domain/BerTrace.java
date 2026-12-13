package radio.model.domain;

import java.util.List;

public record BerTrace(List<Point> points, long intervalMs, double threshold) {
    public BerTrace {
        points = List.copyOf(points);
    }

    public record Point(long timeMs, double errorRate) {}
}
