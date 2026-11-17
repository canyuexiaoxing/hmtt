ALTER TABLE media_article
    ADD COLUMN content_format VARCHAR(16) NOT NULL DEFAULT 'PLAIN_TEXT' COMMENT 'PLAIN_TEXT or RICH_HTML';

CREATE TABLE media_image (
    id BIGINT NOT NULL,
    owner_id BIGINT NOT NULL,
    object_key VARCHAR(255) NOT NULL,
    content_type VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    created_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_time DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_media_image_object_key (object_key),
    KEY idx_media_image_owner_status (owner_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
