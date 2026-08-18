CREATE TABLE media_article (
    id BIGINT NOT NULL COMMENT '稿件主键，由应用生成',
    author_id BIGINT NOT NULL COMMENT '作者用户 ID',
    channel_id BIGINT NOT NULL COMMENT '频道 ID，由文章服务维护频道主数据',
    title VARCHAR(128) NOT NULL COMMENT '稿件标题',
    content LONGTEXT NOT NULL COMMENT '稿件正文',
    status VARCHAR(16) NOT NULL COMMENT '状态：DRAFT、PENDING、REJECTED、APPROVED',
    submit_time DATETIME(3) NULL COMMENT '提交审核时间',
    audit_time DATETIME(3) NULL COMMENT '最近审核完成时间',
    audit_reason VARCHAR(500) NULL COMMENT '最近驳回或审核说明',
    version INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    deleted TINYINT NOT NULL DEFAULT 0 COMMENT '逻辑删除：0未删除，1已删除',
    PRIMARY KEY (id),
    KEY idx_media_article_author_status_updated (author_id, status, updated_time),
    KEY idx_media_article_status_submit_time (status, submit_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='自媒体稿件表';

CREATE TABLE media_sensitive_word (
    id BIGINT NOT NULL COMMENT '敏感词主键，由应用生成',
    word VARCHAR(128) NOT NULL COMMENT '敏感词内容',
    match_level TINYINT NOT NULL DEFAULT 1 COMMENT '匹配级别：1提示，2驳回',
    enabled TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用：1启用，0停用',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_media_sensitive_word_word (word),
    KEY idx_media_sensitive_word_enabled (enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='审核敏感词表';

CREATE TABLE media_audit_record (
    id BIGINT NOT NULL COMMENT '审核记录主键，由应用生成',
    media_article_id BIGINT NOT NULL COMMENT '稿件 ID',
    audit_result VARCHAR(16) NOT NULL COMMENT '结果：REJECTED 或 APPROVED',
    audit_reason VARCHAR(500) NULL COMMENT '审核原因',
    auditor_id BIGINT NULL COMMENT '审核人 ID，规则自动审核时为空',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '审核时间',
    PRIMARY KEY (id),
    KEY idx_media_audit_record_article_time (media_article_id, created_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='稿件审核记录表';

CREATE TABLE media_outbox_event (
    id BIGINT NOT NULL COMMENT 'Outbox 事件主键，由应用生成',
    aggregate_id BIGINT NOT NULL COMMENT '聚合根 ID，即稿件 ID',
    event_type VARCHAR(100) NOT NULL COMMENT '事件类型，例如 hmtt.article.published',
    payload JSON NOT NULL COMMENT '事件负载 JSON',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT '投递状态：PENDING、PUBLISHED、FAILED',
    retry_count INT NOT NULL DEFAULT 0 COMMENT '已重试次数',
    next_retry_time DATETIME(3) NULL COMMENT '下次允许重试时间',
    published_time DATETIME(3) NULL COMMENT '成功投递时间',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_media_outbox_event_status_retry (status, next_retry_time),
    KEY idx_media_outbox_event_aggregate (aggregate_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='自媒体服务可靠事件表';
