CREATE TABLE reference_items (
    id          BIGINT       NOT NULL,
    title       VARCHAR(255) NOT NULL,
    type        ENUM('SONG', 'ADVERT', 'JINGLE') NOT NULL,
    owner       VARCHAR(255) NOT NULL,
    duration_ms BIGINT       NOT NULL,

    PRIMARY KEY (id),
    CHECK (duration_ms >= 0)
) ENGINE = InnoDB;


CREATE TABLE sub_fingerprints (
    item_id      BIGINT       NOT NULL,
    frame_index  BIGINT       NOT NULL,
    fingerprint  INT UNSIGNED NOT NULL,

    PRIMARY KEY (item_id, frame_index),
    INDEX idx_sub_fingerprint_value (fingerprint),
    CONSTRAINT fk_sub_fingerprint_item
        FOREIGN KEY (item_id) REFERENCES reference_items (id)
        ON DELETE CASCADE,
    CHECK (frame_index >= 1)
) ENGINE = InnoDB;