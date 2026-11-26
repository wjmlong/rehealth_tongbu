ALTER TABLE hardware_sleep_session
    ADD COLUMN total_sleep_minutes INT NULL AFTER interruption_minutes;
