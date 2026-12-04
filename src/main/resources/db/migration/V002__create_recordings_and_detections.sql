CREATE TABLE recordings (
    id          BIGINT       NOT NULL,
    audio_path  TEXT         NOT NULL,
    started_at  TIMESTAMP(6) NOT NULL,

    PRIMARY KEY (id)
) ENGINE = InnoDB;

CREATE TABLE detections (
    id            BIGINT NOT NULL AUTO_INCREMENT,
    recording_id  BIGINT NOT NULL,
    item_id       BIGINT NOT NULL,
    start_ms      BIGINT NOT NULL,
    end_ms        BIGINT NOT NULL,
    confidence    DOUBLE NOT NULL,

    PRIMARY KEY (id),
    INDEX idx_detections_timeline (recording_id, start_ms),

    CONSTRAINT fk_detections_recording
        FOREIGN KEY (recording_id) REFERENCES recordings (id),

    CONSTRAINT fk_detections_item
        FOREIGN KEY (item_id) REFERENCES reference_items (id),

    CONSTRAINT chk_detection_times
        CHECK (start_ms >= 0 AND end_ms > start_ms)
) ENGINE = InnoDB;