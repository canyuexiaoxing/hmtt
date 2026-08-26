package com.hmtt.media.domain.vo;

import java.time.LocalDateTime;

/**
 * 作者稿件列表使用的轻量摘要，不包含正文内容。
 */
public record MediaArticleSummaryVO(
        Long id,
        Long channelId,
        String title,
        String status,
        String auditReason,
        LocalDateTime submitTime,
        LocalDateTime auditTime,
        LocalDateTime updatedTime
) {
}
