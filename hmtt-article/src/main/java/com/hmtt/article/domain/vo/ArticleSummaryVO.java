package com.hmtt.article.domain.vo;

import java.time.LocalDateTime;

/**
 * 公开文章列表使用的轻量摘要。
 */
public record ArticleSummaryVO(
        Long id,
        Long channelId,
        String title,
        String summary,
        LocalDateTime publishTime,
        long readCount
) {
}
