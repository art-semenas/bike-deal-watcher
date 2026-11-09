ALTER TABLE listing ADD COLUMN category TEXT;
UPDATE listing SET category = 'dviraciai' WHERE category IS NULL;
CREATE INDEX idx_listing_category ON listing (category, status);

ALTER TABLE crawl_run ADD COLUMN category TEXT;
