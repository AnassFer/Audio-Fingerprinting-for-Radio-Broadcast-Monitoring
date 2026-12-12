package radio.model.features;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public record TestBroadcast(Path audioPath, List<ExpectedPlay> expectedPlays) {
    public TestBroadcast {
        Objects.requireNonNull(audioPath, "audioPath");
        expectedPlays = List.copyOf(expectedPlays);
    }

    public record ExpectedPlay(long itemId, long startMs, long endMs) {
        public ExpectedPlay {
            if (startMs < 0 || endMs <= startMs) {
                throw new IllegalArgumentException("Expected plays must have a positive duration and a nonnegative start");
            }
        }
    }
}
