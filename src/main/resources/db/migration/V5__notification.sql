CREATE TABLE notification (
    id         BIGSERIAL PRIMARY KEY,
    listing_id BIGINT      NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    kind       VARCHAR(12) NOT NULL,
    price      NUMERIC(12,2),
    sent_at    TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_notification_listing ON notification (listing_id, kind);
