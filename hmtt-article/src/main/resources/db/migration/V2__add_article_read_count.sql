ALTER TABLE article_info
    ADD COLUMN read_count BIGINT NOT NULL DEFAULT 0
        COMMENT '累计阅读次数'
        AFTER publish_time;
