CREATE TABLE advert_schedule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    item_id BIGINT NOT NULL,
    scheduled_at TIMESTAMP(6) NOT NULL,

    PRIMARY KEY (id),

    CONSTRAINT fk_schedule_item
        FOREIGN KEY (item_id)
        REFERENCES reference_items(id),

    INDEX idx_schedule_item_time (item_id, scheduled_at)
) ENGINE = InnoDB;