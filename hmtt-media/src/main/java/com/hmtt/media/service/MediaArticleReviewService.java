package com.hmtt.media.service;

import com.hmtt.media.domain.dto.ReviewMediaArticleCommand;

/**
 * 管理员对待审核稿件作出人工审核结论。
 */
public interface MediaArticleReviewService {

    /** 由管理员驳回待审核稿件。 */
    void reject(Long auditorId, Long articleId, ReviewMediaArticleCommand command);

    /** 由管理员通过待审核稿件，并创建待投递事件。 */
    void approve(Long auditorId, Long articleId);
}
