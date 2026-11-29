package radio.model.domain;

import java.nio.file.Path;
import java.time.Instant;

public record Recording(long id, Path audioPath, Instant startedAt) {}
