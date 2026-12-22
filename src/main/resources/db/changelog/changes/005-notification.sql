--liquibase formatted sql

--changeset bikemonitor:005-notification
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 select count(*) from information_schema.tables where table_schema = current_schema() and table_name = 'notification'
CREATE TABLE notification (
    id         BIGSERIAL PRIMARY KEY,
    listing_id BIGINT      NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    kind       VARCHAR(12) NOT NULL,
    price      NUMERIC(12,2),
    sent_at    TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_notification_listing ON notification (listing_id, kind);
