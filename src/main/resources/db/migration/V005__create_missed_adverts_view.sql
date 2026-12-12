CREATE VIEW missed_adverts AS
SELECT
    a.id AS schedule_id,
    a.item_id,
    i.title,
    i.owner,
    a.scheduled_at
FROM advert_schedule a
JOIN reference_items i
    ON a.item_id = i.id
WHERE i.type = 'ADVERT'
AND
NOT EXISTS (
    SELECT 1 FROM detections d
    JOIN recordings r
        ON d.recording_id = r.id
    WHERE d.item_id = a.item_id
    AND TIMESTAMPADD(
        MICROSECOND,
        d.start_ms * 1000,
        r.started_at
    )

    -- Allowing a 5 second delay
    BETWEEN
        a.scheduled_at - INTERVAL 5 SECOND AND a.scheduled_at + INTERVAL 5 SECOND
);