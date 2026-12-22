--liquibase formatted sql

--changeset bikemonitor:004-details
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 select count(*) from information_schema.columns where table_schema = current_schema() and table_name = 'listing' and column_name = 'details'
ALTER TABLE listing ADD COLUMN description TEXT;
ALTER TABLE listing ADD COLUMN details JSONB;
ALTER TABLE listing ADD COLUMN details_fetched_at TIMESTAMPTZ;
ALTER TABLE listing ADD COLUMN details_attempts INT NOT NULL DEFAULT 0;

CREATE INDEX idx_listing_details_pending ON listing (category, first_seen)
    WHERE details_fetched_at IS NULL AND status = 'active';
