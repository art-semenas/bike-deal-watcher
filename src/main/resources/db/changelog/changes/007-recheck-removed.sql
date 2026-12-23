--liquibase formatted sql

--changeset bikemonitor:007-recheck-removed
-- Pages checked before the "Skelbimas pašalintas" notice was recognised were kept active by mistake: check them again.
UPDATE listing SET gone_checked_at = NULL WHERE status = 'active' AND gone_checked_at IS NOT NULL;
