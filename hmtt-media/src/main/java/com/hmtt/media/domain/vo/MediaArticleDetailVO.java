package com.hmtt.media.domain.vo;

import java.time.LocalDateTime;

/**
 * 作者查看本人稿件时返回的完整详情，包含正文和审核结果。
 */
public record MediaArticleDetailVO(
        Long id,
        Long channelId,
        String title,
        String content,
        String status,
        LocalDateTime submitTime,
        LocalDateTime auditTime,
        String auditReason,
        Integer version,
        LocalDateTime createdTime,
        LocalDateTime updatedTime,
        String contentFormat
) {
    public MediaArticleDetailVO(Long id, Long channelId, String title, String content, String status,
                                LocalDateTime submitTime, LocalDateTime auditTime, String auditReason,
                                Integer version, LocalDateTime createdTime, LocalDateTime updatedTime) {
        this(id, channelId, title, content, status, submitTime, auditTime, auditReason, version,
                createdTime, updatedTime, "PLAIN_TEXT");
    }
}
