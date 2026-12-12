package radio.model.domain;

import java.time.LocalDate;

public record DailyPlayCount(long itemId, LocalDate playDate, long playCount) {}