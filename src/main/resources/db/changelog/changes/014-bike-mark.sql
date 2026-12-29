--liquibase formatted sql

--changeset bikemonitor:014-bike-mark
-- The owner's own mark and note about a bike, written on the web page. They stay after the ad is removed.
CREATE TABLE bike_mark (
    listing_id BIGINT PRIMARY KEY REFERENCES listing (id) ON DELETE CASCADE,
    mark       VARCHAR(20),
    note       TEXT,
    updated_at TIMESTAMPTZ NOT NULL
);
COMMENT ON COLUMN bike_mark.mark IS 'INTERESTING, CONTACTED, VIEWED or REJECTED; NULL: no mark';
