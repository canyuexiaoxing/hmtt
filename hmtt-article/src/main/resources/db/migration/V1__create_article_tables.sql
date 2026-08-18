CREATE TABLE article_channel (
    id BIGINT NOT NULL COMMENT '频道主键，初始频道采用固定 ID',
    name VARCHAR(32) NOT NULL COMMENT '频道名称',
    description VARCHAR(128) NULL COMMENT '频道说明',
    sort_order INT NOT NULL DEFAULT 0 COMMENT '展示排序，数值越小越靠前',
    enabled TINYINT NOT NULL DEFAULT 1 COMMENT '是否启用：1启用，0停用',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_article_channel_name (name),
    KEY idx_article_channel_enabled_sort (enabled, sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='公开文章频道表';

CREATE TABLE article_info (
    id BIGINT NOT NULL COMMENT '公开文章主键，由应用生成',
    source_media_article_id BIGINT NOT NULL COMMENT '自媒体来源稿件 ID，用于消费幂等',
    author_id BIGINT NOT NULL COMMENT '作者用户 ID',
    channel_id BIGINT NOT NULL COMMENT '频道 ID',
    title VARCHAR(128) NOT NULL COMMENT '文章标题',
    content LONGTEXT NOT NULL COMMENT '文章正文',
    status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT '公开状态，第一期仅允许 PUBLISHED',
    publish_time DATETIME(3) NOT NULL COMMENT '发布时间',
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_article_info_source_media_article (source_media_article_id),
    KEY idx_article_info_channel_publish (channel_id, publish_time),
    KEY idx_article_info_status_publish (status, publish_time),
    CONSTRAINT fk_article_info_channel_id FOREIGN KEY (channel_id) REFERENCES article_channel (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='公开文章表';

INSERT INTO article_channel (id, name, description, sort_order, enabled) VALUES
    (1, '推荐', '综合推荐内容', 1, 1),
    (2, '科技', '科技与互联网内容', 2, 1),
    (3, '财经', '财经与商业内容', 3, 1),
    (4, '社会', '社会资讯内容', 4, 1),
    (5, '娱乐', '文化娱乐内容', 5, 1);
