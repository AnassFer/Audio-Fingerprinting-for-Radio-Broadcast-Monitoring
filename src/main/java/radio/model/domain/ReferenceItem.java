package radio.model.domain;

public record ReferenceItem(long id, String title, ContentType type, String owner, long durationMs) {}
