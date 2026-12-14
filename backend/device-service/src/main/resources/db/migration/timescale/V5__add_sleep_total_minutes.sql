ALTER TABLE hardware_sleep_session
    ADD COLUMN IF NOT EXISTS total_sleep_minutes integer;

ALTER TABLE hardware_sleep_session
    DROP CONSTRAINT IF EXISTS ck_hardware_sleep_total_minutes;

ALTER TABLE hardware_sleep_session
    ADD CONSTRAINT ck_hardware_sleep_total_minutes
        CHECK (total_sleep_minutes IS NULL OR total_sleep_minutes >= 0);
