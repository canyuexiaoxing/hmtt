package com.hmtt.article.domain.vo;

import java.util.List;

/**
 * 公开文章分页响应。
 *
 * @param page 当前页码，从 1 开始
 * @param size 每页条数
 * @param total 符合条件的文章总数
 * @param records 当前页的文章摘要
 */
public record ArticlePageVO(
        long page,
        long size,
        long total,
        List<ArticleSummaryVO> records
) {
}
