package radio.model.domain;

import java.time.Instant;

public record ScheduledAdvert(long itemId, Instant scheduledAt) {}