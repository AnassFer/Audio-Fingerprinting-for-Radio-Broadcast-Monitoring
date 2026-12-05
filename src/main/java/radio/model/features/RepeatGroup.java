package radio.model.features;

import java.util.List;

public record RepeatGroup(List<TimeInterval> intervals) {
    public RepeatGroup {
        intervals = List.copyOf(intervals);
        if (intervals.size() < 2) {
            throw new IllegalArgumentException("A repeat group needs at least two intervals");
        }
    }
}
