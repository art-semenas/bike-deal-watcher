--liquibase formatted sql

--changeset bikemonitor:002-crawl-run-mode
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 select count(*) from information_schema.columns where table_schema = current_schema() and table_name = 'crawl_run' and column_name = 'mode'
ALTER TABLE crawl_run ADD COLUMN mode VARCHAR(12) NOT NULL DEFAULT 'legacy';
ALTER TABLE crawl_run ADD COLUMN removed_count INT NOT NULL DEFAULT 0;
