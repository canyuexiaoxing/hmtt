package com.hmtt.article.domain.cache;

import java.time.LocalDateTime;

/** 缓存中的文章静态详情，不包含实时阅读量。 */
public record CachedArticleDetail(Long id, Long authorId, Long channelId,
                                  String title, String content, LocalDateTime publishTime, String contentFormat) {
    public CachedArticleDetail(Long id, Long authorId, Long channelId, String title,
                               String content, LocalDateTime publishTime) {
        this(id, authorId, channelId, title, content, publishTime, "PLAIN_TEXT");
    }
}
