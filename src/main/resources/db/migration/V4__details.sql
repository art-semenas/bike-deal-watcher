ALTER TABLE listing ADD COLUMN description TEXT;
ALTER TABLE listing ADD COLUMN details JSONB;
ALTER TABLE listing ADD COLUMN details_fetched_at TIMESTAMPTZ;
ALTER TABLE listing ADD COLUMN details_attempts INT NOT NULL DEFAULT 0;

CREATE INDEX idx_listing_details_pending ON listing (category, first_seen)
    WHERE details_fetched_at IS NULL AND status = 'active';
