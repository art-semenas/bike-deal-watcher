--liquibase formatted sql

--changeset bikemonitor:008-recheck-unavailable
-- 007 recognised only removed listings. Expired, hidden and blocked ones were kept active by mistake: check them again.
UPDATE listing SET gone_checked_at = NULL WHERE status = 'active' AND gone_checked_at IS NOT NULL;
