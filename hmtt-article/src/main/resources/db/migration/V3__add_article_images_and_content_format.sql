ALTER TABLE article_info
    ADD COLUMN content_format VARCHAR(16) NOT NULL DEFAULT 'PLAIN_TEXT' COMMENT 'PLAIN_TEXT or RICH_HTML';

CREATE TABLE article_image (
    id BIGINT NOT NULL,
    article_id BIGINT NOT NULL,
    image_id BIGINT NOT NULL,
    object_key VARCHAR(255) NOT NULL,
    content_type VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_article_image_article_image (article_id, image_id),
    KEY idx_article_image_image_id (image_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
