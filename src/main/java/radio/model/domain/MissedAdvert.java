package radio.model.domain;

import java.time.Instant;

public record MissedAdvert(
        long scheduleId,
        long itemId,
        String title,
        String owner,
        Instant scheduledAt
) {}