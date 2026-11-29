package radio.model.domain;

public record Detection(long recordingId, long itemId, long startMs, long endMs, double confidence) {}
