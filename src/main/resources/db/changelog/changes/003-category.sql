--liquibase formatted sql

--changeset bikemonitor:003-category
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 select count(*) from information_schema.columns where table_schema = current_schema() and table_name = 'listing' and column_name = 'category'
ALTER TABLE listing ADD COLUMN category TEXT;
UPDATE listing SET category = 'dviraciai' WHERE category IS NULL;
CREATE INDEX idx_listing_category ON listing (category, status);

ALTER TABLE crawl_run ADD COLUMN category TEXT;
