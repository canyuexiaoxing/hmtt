ALTER TABLE media_outbox_event
    ADD COLUMN locked_until DATETIME(3) NULL COMMENT '投递器处理锁截止时间' AFTER next_retry_time,
    ADD COLUMN last_error VARCHAR(1000) NULL COMMENT '最近一次投递失败原因' AFTER locked_until,
    ADD KEY idx_media_outbox_event_status_lock (status, locked_until);
