package com.hmtt.article.service;

import com.hmtt.article.domain.vo.ArticleDetailVO;
import com.hmtt.article.domain.vo.ArticlePageVO;

/**
 * 提供仅面向已公开文章的读取能力。
 */
public interface ArticleReadService {

    /** 分页查询已发布文章，可选按频道筛选。 */
    ArticlePageVO listPublished(long page, long size, Long channelId);

    /** 查询一篇已发布文章的完整内容。 */
    ArticleDetailVO getPublishedDetail(Long articleId);
}
