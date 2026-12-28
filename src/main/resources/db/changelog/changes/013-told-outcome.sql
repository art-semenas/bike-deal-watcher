--liquibase formatted sql

--changeset bikemonitor:013-told-outcome
-- After a change of rules, Telegram repeats only the bikes whose answer differs from the last one sent.
ALTER TABLE notification ADD COLUMN outcome VARCHAR(10);
COMMENT ON COLUMN notification.outcome IS 'What the message said: SEND, REVIEW or DROP. NULL in older rows: unknown';
ALTER TABLE rules_version ADD COLUMN announced_at TIMESTAMPTZ;
COMMENT ON COLUMN rules_version.announced_at IS 'When Telegram was brought in line with these rules, NULL: never';
