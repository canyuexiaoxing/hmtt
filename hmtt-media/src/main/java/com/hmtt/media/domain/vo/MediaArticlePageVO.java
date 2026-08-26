package com.hmtt.media.domain.vo;

import java.util.List;

/**
 * 当前作者稿件的分页响应。
 */
public record MediaArticlePageVO(
        long page,
        long size,
        long total,
        List<MediaArticleSummaryVO> records
) {
}
