CREATE VIEW plays_per_item_per_day AS
SELECT
    d.item_id,
    DATE(TIMESTAMPADD(MICROSECOND, d.start_ms * 1000, r.started_at)) AS play_date,
    COUNT(*) AS play_count
FROM detections d
JOIN recordings r ON r.id = d.recording_id
GROUP BY
    d.item_id,
    DATE(
        TIMESTAMPADD(MICROSECOND, d.start_ms * 1000, r.started_at)
    );



CREATE VIEW airtime_per_owner AS
SELECT i.owner, SUM(d.end_ms - d.start_ms) AS total_airtime_ms
FROM detections d
JOIN reference_items i ON i.id = d.item_id
GROUP BY i.owner;