package com.hmtt.article.domain.vo;

import java.time.LocalDateTime;

/**
 * 公开文章详情。
 */
public record ArticleDetailVO(
        Long id,
        Long authorId,
        Long channelId,
        String title,
        String content,
        LocalDateTime publishTime,
        long readCount,
        String contentFormat
) {
    public ArticleDetailVO(Long id, Long authorId, Long channelId, String title, String content,
                           LocalDateTime publishTime, long readCount) {
        this(id, authorId, channelId, title, content, publishTime, readCount, "PLAIN_TEXT");
    }
}
