--liquibase formatted sql

--changeset bikemonitor:006-listing-category
-- A listing can be in several site categories at once. listing.category could hold only the last one crawled.
CREATE TABLE listing_category (
    listing_id BIGINT      NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    category   TEXT        NOT NULL,
    first_seen TIMESTAMPTZ NOT NULL,
    last_seen  TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (listing_id, category)
);
CREATE INDEX idx_listing_category_category ON listing_category (category);

INSERT INTO listing_category (listing_id, category, first_seen, last_seen)
SELECT id, category, first_seen, last_seen FROM listing WHERE category IS NOT NULL;

COMMENT ON COLUMN listing.category IS 'Category the listing was first found in. All categories: listing_category.';

--changeset bikemonitor:006-gone-check
-- complete: the full sweep reached the real end of the list, so listings it did not see may be gone.
ALTER TABLE crawl_run ADD COLUMN complete BOOLEAN NOT NULL DEFAULT false;
-- when the listing's own page was last opened to see whether it still exists
ALTER TABLE listing ADD COLUMN gone_checked_at TIMESTAMPTZ;
