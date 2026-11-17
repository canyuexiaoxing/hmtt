package com.hmtt.media.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.media.domain.MediaArticleStatus;
import com.hmtt.media.content.RichContentService;
import com.hmtt.media.domain.OutboxEventStatus;
import com.hmtt.media.domain.dto.ReviewMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.entity.MediaAuditRecord;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import com.hmtt.media.service.MediaArticleReviewService;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 人工审核稿件服务实现。
 *
 * <p>审核通过时，将稿件状态、审核记录和 Outbox 事件置于同一事务，
 * 后续投递器只处理已提交的 Outbox 事件。</p>
 */
@Service
public class MediaArticleReviewServiceImpl implements MediaArticleReviewService {

    private static final String ARTICLE_PUBLISHED_EVENT_TYPE = "hmtt.article.published";

    private final MediaArticleMapper mediaArticleMapper;
    private final MediaAuditRecordMapper mediaAuditRecordMapper;
    private final MediaOutboxEventMapper mediaOutboxEventMapper;
    private final ObjectMapper objectMapper;
    private final RichContentService richContentService;

    /** 注入审核所需的数据访问组件和 JSON 序列化器。 */
    public MediaArticleReviewServiceImpl(MediaArticleMapper mediaArticleMapper,
                                         MediaAuditRecordMapper mediaAuditRecordMapper,
                                         MediaOutboxEventMapper mediaOutboxEventMapper,
                                         ObjectMapper objectMapper, RichContentService richContentService) {
        this.mediaArticleMapper = mediaArticleMapper;
        this.mediaAuditRecordMapper = mediaAuditRecordMapper;
        this.mediaOutboxEventMapper = mediaOutboxEventMapper;
        this.objectMapper = objectMapper;
        this.richContentService = richContentService;
    }

    /**
     * 人工驳回待审核稿件，并记录可反馈给作者的原因。
     */
    @Override
    @Transactional
    public void reject(Long auditorId, Long articleId, ReviewMediaArticleCommand command) {
        if (command.getReason() == null || command.getReason().isBlank()) {
            throw new MediaArticleException("驳回原因不能为空");
        }

        MediaArticle article = findPendingArticle(articleId);
        LocalDateTime now = LocalDateTime.now();
        updateReviewStatus(article, MediaArticleStatus.REJECTED, command.getReason(), now);
        saveAuditRecord(articleId, MediaArticleStatus.REJECTED, command.getReason(), auditorId);
    }

    /**
     * 人工通过待审核稿件，并可靠地保存待投递的公开文章事件。
     */
    @Override
    @Transactional
    public void approve(Long auditorId, Long articleId) {
        MediaArticle article = findPendingArticle(articleId);
        LocalDateTime now = LocalDateTime.now();
        Long eventId = IdWorker.getId();
        String payload = serializePublishedEvent(article, eventId, now);

        updateReviewStatus(article, MediaArticleStatus.APPROVED, null, now);
        saveAuditRecord(articleId, MediaArticleStatus.APPROVED, null, auditorId);
        saveOutboxEvent(articleId, eventId, payload);
    }

    /** 查询未删除且正处于待审核状态的稿件。 */
    private MediaArticle findPendingArticle(Long articleId) {
        MediaArticle article = mediaArticleMapper.selectById(articleId);
        if (article == null || Integer.valueOf(1).equals(article.getDeleted())) {
            throw new MediaArticleException("稿件不存在");
        }
        if (!MediaArticleStatus.PENDING.name().equals(article.getStatus())) {
            throw new MediaArticleException("当前稿件状态不允许人工审核");
        }
        return article;
    }

    /** 使用版本号条件更新审核状态，避免并发审核覆盖。 */
    private void updateReviewStatus(MediaArticle article, MediaArticleStatus targetStatus,
                                    String reason, LocalDateTime auditTime) {
        boolean updated = mediaArticleMapper.update(
                null,
                new LambdaUpdateWrapper<MediaArticle>()
                        .eq(MediaArticle::getId, article.getId())
                        .eq(MediaArticle::getDeleted, 0)
                        .eq(MediaArticle::getStatus, MediaArticleStatus.PENDING.name())
                        .eq(MediaArticle::getVersion, article.getVersion())
                        .set(MediaArticle::getStatus, targetStatus.name())
                        .set(MediaArticle::getAuditTime, auditTime)
                        .set(MediaArticle::getAuditReason, reason)
                        .set(MediaArticle::getVersion, article.getVersion() + 1)
        ) == 1;
        if (!updated) {
            throw new MediaArticleException("稿件状态已变更，请刷新后重试");
        }
    }

    /** 保存一次人工审核的可追踪记录。 */
    private void saveAuditRecord(Long articleId, MediaArticleStatus result, String reason, Long auditorId) {
        MediaAuditRecord auditRecord = new MediaAuditRecord();
        auditRecord.setId(IdWorker.getId());
        auditRecord.setMediaArticleId(articleId);
        auditRecord.setAuditResult(result.name());
        auditRecord.setAuditReason(reason);
        auditRecord.setAuditorId(auditorId);
        mediaAuditRecordMapper.insert(auditRecord);
    }

    /** 保存待投递的公开文章事件。 */
    private void saveOutboxEvent(Long articleId, Long eventId, String payload) {
        MediaOutboxEvent outboxEvent = new MediaOutboxEvent();
        outboxEvent.setId(eventId);
        outboxEvent.setAggregateId(articleId);
        outboxEvent.setEventType(ARTICLE_PUBLISHED_EVENT_TYPE);
        outboxEvent.setPayload(payload);
        outboxEvent.setStatus(OutboxEventStatus.PENDING.name());
        outboxEvent.setRetryCount(0);
        mediaOutboxEventMapper.insert(outboxEvent);
    }

    /** 将已审核通过的稿件快照序列化为跨服务事件 JSON。 */
    private String serializePublishedEvent(MediaArticle article, Long eventId, LocalDateTime publishedTime) {
        ArticlePublishedEvent event = new ArticlePublishedEvent(
                eventId,
                article.getId(),
                article.getAuthorId(),
                article.getChannelId(),
                article.getTitle(),
                article.getContent(),
                publishedTime,
                article.getContentFormat() == null ? "PLAIN_TEXT" : article.getContentFormat(),
                richContentService.prepare(article.getAuthorId(), article.getContentFormat(), article.getContent()).images()
        );
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("公开文章事件序列化失败", exception);
        }
    }
}
