--liquibase formatted sql

--changeset bikemonitor:009-site-problem
-- Troubles with reading the site, so that each one is reported to Telegram once, also after a restart.
CREATE TABLE site_problem (
    id                   BIGSERIAL PRIMARY KEY,
    kind                 VARCHAR(20) NOT NULL,
    subject              TEXT        NOT NULL,
    detail               TEXT,
    opened_at            TIMESTAMPTZ NOT NULL,
    reported_at          TIMESTAMPTZ,
    resolved_at          TIMESTAMPTZ,
    recovery_reported_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_site_problem_open ON site_problem (kind, subject) WHERE resolved_at IS NULL;
