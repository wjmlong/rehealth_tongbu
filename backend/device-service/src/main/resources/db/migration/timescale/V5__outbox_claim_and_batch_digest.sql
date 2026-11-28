ALTER TABLE hardware_upload_batch ADD COLUMN content_digest varchar(64);
CREATE INDEX idx_hardware_outbox_claim
    ON hardware_outbox (available_at, created_at, id)
    WHERE status IN ('PENDING', 'FAILED', 'PUBLISHING');
DROP INDEX idx_hardware_outbox_dispatch;

-- A matching source row needs no write. A mismatched row aborts the whole batch,
-- including when the JDBC driver rewrites a batch and cannot report per-row counts.
CREATE FUNCTION rehealth_skip_matching_source(matches boolean) RETURNS boolean
LANGUAGE plpgsql AS $$
BEGIN
    IF matches IS NOT TRUE THEN
        RAISE EXCEPTION USING ERRCODE = 'RH409', MESSAGE = 'TELEMETRY_SOURCE_CONFLICT';
    END IF;
    RETURN false;
END;
$$;
