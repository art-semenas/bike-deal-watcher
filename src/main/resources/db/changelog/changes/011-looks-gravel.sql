--liquibase formatted sql

--changeset bikemonitor:011-looks-gravel
-- The title or the model names a gravel bike, whatever category the seller chose. Set by every crawl (GravelBikes).
ALTER TABLE listing ADD COLUMN looks_gravel BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_listing_looks_gravel ON listing (id) WHERE looks_gravel;
