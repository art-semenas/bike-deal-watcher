--liquibase formatted sql

--changeset bikemonitor:001-init
--preconditions onFail:MARK_RAN onError:HALT
--precondition-sql-check expectedResult:0 select count(*) from information_schema.tables where table_schema = current_schema() and table_name = 'listing'
CREATE TABLE listing (
    id              BIGSERIAL PRIMARY KEY,
    external_id     BIGINT        NOT NULL UNIQUE,
    url             TEXT          NOT NULL,
    title           TEXT          NOT NULL,
    price           NUMERIC(12,2),
    currency        VARCHAR(3),
    city            TEXT,
    posted_relative TEXT,
    params          JSONB         NOT NULL DEFAULT '[]'::jsonb,
    image_url       TEXT,
    status          VARCHAR(10)   NOT NULL DEFAULT 'active',
    first_seen      TIMESTAMPTZ   NOT NULL,
    last_seen       TIMESTAMPTZ   NOT NULL
);

CREATE INDEX idx_listing_last_seen ON listing (last_seen);
CREATE INDEX idx_listing_status ON listing (status);

CREATE TABLE price_history (
    id         BIGSERIAL PRIMARY KEY,
    listing_id BIGINT      NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    price      NUMERIC(12,2),
    currency   VARCHAR(3),
    seen_at    TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_price_history_listing ON price_history (listing_id, seen_at);

CREATE TABLE crawl_run (
    id            BIGSERIAL PRIMARY KEY,
    started_at    TIMESTAMPTZ NOT NULL,
    finished_at   TIMESTAMPTZ,
    pages         INT NOT NULL DEFAULT 0,
    parsed        INT NOT NULL DEFAULT 0,
    new_count     INT NOT NULL DEFAULT 0,
    price_changes INT NOT NULL DEFAULT 0,
    status        VARCHAR(10) NOT NULL
);
