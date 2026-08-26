package com.hmtt.media.service;

import com.hmtt.media.domain.dto.CreateMediaArticleCommand;
import com.hmtt.media.domain.dto.UpdateMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.vo.MediaArticleDetailVO;
import com.hmtt.media.domain.vo.MediaArticlePageVO;

/**
 * 作者稿件的创建、编辑和提交审核服务。
 */
public interface MediaArticleService {

    /** 为当前作者创建一篇草稿。 */
    MediaArticle createDraft(Long authorId, CreateMediaArticleCommand command);

    /** 修改当前作者仍可编辑的稿件。 */
    void updateDraft(Long authorId, Long articleId, UpdateMediaArticleCommand command);

    /** 将当前作者的稿件提交审核。 */
    void submitForReview(Long authorId, Long articleId);

    /** 分页查询当前作者未删除的稿件，可按状态筛选。 */
    MediaArticlePageVO listMine(Long authorId, long page, long size, String status);

    /** 查询当前作者归属的稿件完整详情。 */
    MediaArticleDetailVO getMineDetail(Long authorId, Long articleId);
}
