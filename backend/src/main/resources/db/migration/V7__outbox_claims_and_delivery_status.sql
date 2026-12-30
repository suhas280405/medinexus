ALTER TABLE notification_outbox
    MODIFY COLUMN status ENUM('PENDING', 'PROCESSING', 'SENT', 'DEAD_LETTER', 'ACCEPTED')
        NOT NULL DEFAULT 'PENDING',
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- Old SENT rows recorded HTTP acceptance only. Check Go for their final status.
UPDATE notification_outbox
SET status = 'ACCEPTED', next_attempt_at = CURRENT_TIMESTAMP(6), sent_at = NULL, attempts = 0
WHERE status = 'SENT';

UPDATE notification_outbox
SET status = 'PENDING', next_attempt_at = CURRENT_TIMESTAMP(6)
WHERE status = 'PROCESSING';
