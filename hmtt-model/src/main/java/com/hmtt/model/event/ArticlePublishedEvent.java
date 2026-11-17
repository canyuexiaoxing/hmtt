package com.hmtt.model.event;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 自媒体稿件审核通过后发往文章服务的事件契约。
 *
 * <p>只包含跨服务创建公开文章所需的不可变快照，不引用任何服务内部实体。</p>
 */
public record ArticlePublishedEvent(
        Long eventId,
        Long sourceMediaArticleId,
        Long authorId,
        Long channelId,
        String title,
        String content,
        LocalDateTime publishedTime,
        String contentFormat,
        List<PublishedImage> images
) {
    public ArticlePublishedEvent(Long eventId, Long sourceMediaArticleId, Long authorId, Long channelId,
                                 String title, String content, LocalDateTime publishedTime) {
        this(eventId, sourceMediaArticleId, authorId, channelId, title, content, publishedTime,
                "PLAIN_TEXT", List.of());
    }
}
