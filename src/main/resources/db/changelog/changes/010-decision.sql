--liquibase formatted sql

--changeset bikemonitor:010-decision
-- What the rules decided about every bike and why. A row is added only when the answer changes.
CREATE TABLE rules_version (
    id         BIGSERIAL PRIMARY KEY,
    hash       VARCHAR(64) NOT NULL UNIQUE,
    settings   TEXT        NOT NULL,
    first_used TIMESTAMPTZ NOT NULL
);

CREATE TABLE decision (
    id            BIGSERIAL PRIMARY KEY,
    listing_id    BIGINT      NOT NULL REFERENCES listing (id) ON DELETE CASCADE,
    outcome       VARCHAR(10) NOT NULL,
    reason        TEXT,
    price         NUMERIC(12,2),
    score         INT,
    score_known   INT,
    rules_id      BIGINT      NOT NULL REFERENCES rules_version (id),
    last_rules_id BIGINT      NOT NULL REFERENCES rules_version (id),
    decided_at    TIMESTAMPTZ NOT NULL
);
COMMENT ON COLUMN decision.rules_id IS 'Rules that gave this answer first';
COMMENT ON COLUMN decision.last_rules_id IS 'Newest rules that still gave the same answer';
CREATE INDEX idx_decision_listing ON decision (listing_id, id DESC);

-- by_rules: the answer changed at the first check with new rules or settings
CREATE VIEW decision_history AS
SELECT d.id, d.decided_at, l.title, d.outcome, d.reason, d.price, d.score, d.score_known,
       lag(d.outcome) OVER w AS old_outcome, lag(d.reason) OVER w AS old_reason,
       lag(d.price) OVER w AS old_price, lag(d.score) OVER w AS old_score,
       d.rules_id, coalesce(lag(d.last_rules_id) OVER w <> d.rules_id, false) AS by_rules,
       lead(d.id) OVER w IS NULL AS latest, l.status, l.url, d.listing_id
  FROM decision d JOIN listing l ON l.id = d.listing_id
WINDOW w AS (PARTITION BY d.listing_id ORDER BY d.id);

--changeset bikemonitor:010-notification-once
-- An alert is written down before it is sent, and delivered is set afterwards.
ALTER TABLE notification ADD COLUMN delivered BOOLEAN NOT NULL DEFAULT TRUE;
CREATE UNIQUE INDEX uq_notification_new ON notification (listing_id) WHERE kind = 'new';
CREATE UNIQUE INDEX uq_notification_price_drop ON notification (listing_id, price) WHERE kind = 'price_drop';
