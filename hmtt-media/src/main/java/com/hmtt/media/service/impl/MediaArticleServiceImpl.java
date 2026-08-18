package com.hmtt.media.service.impl;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.media.audit.ContentAuditResult;
import com.hmtt.media.audit.MediaContentAuditor;
import com.hmtt.media.domain.MediaArticleStatus;
import com.hmtt.media.domain.dto.CreateMediaArticleCommand;
import com.hmtt.media.domain.dto.UpdateMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.entity.MediaAuditRecord;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.service.MediaArticleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumSet;

/**
 * 自媒体稿件服务实现。
 *
 * <p>所有修改都把作者 ID、状态和版本号作为更新条件，避免越权写入和并发覆盖。</p>
 */
@Service
public class MediaArticleServiceImpl implements MediaArticleService {

    private static final EnumSet<MediaArticleStatus> EDITABLE_STATUSES =
            EnumSet.of(MediaArticleStatus.DRAFT, MediaArticleStatus.REJECTED);

    private final MediaArticleMapper mediaArticleMapper;

    private final MediaAuditRecordMapper mediaAuditRecordMapper;

    private final MediaContentAuditor mediaContentAuditor;

    /** 注入稿件、审核记录和内容审核依赖。 */
    public MediaArticleServiceImpl(MediaArticleMapper mediaArticleMapper, MediaAuditRecordMapper mediaAuditRecordMapper,
                                   MediaContentAuditor mediaContentAuditor) {
        this.mediaArticleMapper = mediaArticleMapper;
        this.mediaAuditRecordMapper = mediaAuditRecordMapper;
        this.mediaContentAuditor = mediaContentAuditor;
    }

    /**
     * 创建一篇归属于当前作者的草稿。
     */
    @Override
    @Transactional
    public MediaArticle createDraft(Long authorId, CreateMediaArticleCommand command) {
        MediaArticle article = new MediaArticle();
        article.setId(IdWorker.getId());
        article.setAuthorId(authorId);
        article.setChannelId(command.getChannelId());
        article.setTitle(command.getTitle());
        article.setContent(command.getContent());
        article.setStatus(MediaArticleStatus.DRAFT.name());
        article.setVersion(0);
        article.setDeleted(0);
        mediaArticleMapper.insert(article);
        return article;
    }

    /**
     * 仅允许作者修改草稿或已驳回稿件。
     */
    @Override
    @Transactional
    public void updateDraft(Long authorId, Long articleId, UpdateMediaArticleCommand command) {
        MediaArticle article = findOwnedArticle(authorId, articleId);
        MediaArticleStatus currentStatus = parseStatus(article);
        if (!EDITABLE_STATUSES.contains(currentStatus)) {
            throw new MediaArticleException("当前稿件状态不允许修改");
        }

        boolean updated = mediaArticleMapper.update(
                null,
                new LambdaUpdateWrapper<MediaArticle>()
                        .eq(MediaArticle::getId, articleId)
                        .eq(MediaArticle::getAuthorId, authorId)
                        .eq(MediaArticle::getDeleted, 0)
                        .eq(MediaArticle::getStatus, currentStatus.name())
                        .eq(MediaArticle::getVersion, article.getVersion())
                        .set(MediaArticle::getChannelId, command.getChannelId())
                        .set(MediaArticle::getTitle, command.getTitle())
                        .set(MediaArticle::getContent, command.getContent())
                        .set(MediaArticle::getVersion, article.getVersion() + 1)
        ) == 1;
        if (!updated) {
            throw new MediaArticleException("稿件状态已变更，请刷新后重试");
        }
    }

    /**
     * 将可编辑稿件提交到人工审核队列。
     */
    @Override
    @Transactional
    public void submitForReview(Long authorId, Long articleId) {
        MediaArticle article = findOwnedArticle(authorId, articleId);
        MediaArticleStatus currentStatus = parseStatus(article);
        if (!EDITABLE_STATUSES.contains(currentStatus)) {
            throw new MediaArticleException("当前稿件状态不允许提交审核");
        }

        ContentAuditResult auditResult = mediaContentAuditor.audit(article.getTitle(), article.getContent());
        if (auditResult.shouldReject()) {
            rejectByRules(authorId, article, currentStatus, auditResult.formatReasons());
            return;
        }

        boolean updated = mediaArticleMapper.update(
                null,
                new LambdaUpdateWrapper<MediaArticle>()
                        .eq(MediaArticle::getId, articleId)
                        .eq(MediaArticle::getAuthorId, authorId)
                        .eq(MediaArticle::getDeleted, 0)
                        .eq(MediaArticle::getStatus, currentStatus.name())
                        .eq(MediaArticle::getVersion, article.getVersion())
                        .set(MediaArticle::getStatus, MediaArticleStatus.PENDING.name())
                        .set(MediaArticle::getSubmitTime, LocalDateTime.now())
                        .set(MediaArticle::getAuditReason, null)
                        .set(MediaArticle::getVersion, article.getVersion() + 1)
        ) == 1;
        if (!updated) {
            throw new MediaArticleException("稿件状态已变更，请刷新后重试");
        }
    }

    /**
     * 查询未删除稿件并确认其归属当前作者。
     */
    private MediaArticle findOwnedArticle(Long authorId, Long articleId) {
        MediaArticle article = mediaArticleMapper.selectById(articleId);
        if (article == null || Integer.valueOf(1).equals(article.getDeleted())) {
            throw new MediaArticleException("稿件不存在");
        }
        if (!authorId.equals(article.getAuthorId())) {
            throw new MediaArticleException("无权操作该稿件");
        }
        return article;
    }

    /** 将数据库状态文本转换为受限的状态枚举。 */
    private MediaArticleStatus parseStatus(MediaArticle article) {
        try {
            return MediaArticleStatus.valueOf(article.getStatus());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new MediaArticleException("稿件状态异常");
        }
    }

    /**
     * 将明确违规稿件直接驳回，并为后续人工排查保留审核记录。
     */
    private void rejectByRules(Long authorId, MediaArticle article, MediaArticleStatus currentStatus, String reason) {
        LocalDateTime now = LocalDateTime.now();
        boolean updated = mediaArticleMapper.update(
                null,
                new LambdaUpdateWrapper<MediaArticle>()
                        .eq(MediaArticle::getId, article.getId())
                        .eq(MediaArticle::getAuthorId, authorId)
                        .eq(MediaArticle::getDeleted, 0)
                        .eq(MediaArticle::getStatus, currentStatus.name())
                        .eq(MediaArticle::getVersion, article.getVersion())
                        .set(MediaArticle::getStatus, MediaArticleStatus.REJECTED.name())
                        .set(MediaArticle::getAuditTime, now)
                        .set(MediaArticle::getAuditReason, reason)
                        .set(MediaArticle::getVersion, article.getVersion() + 1)
        ) == 1;
        if (!updated) {
            throw new MediaArticleException("稿件状态已变更，请刷新后重试");
        }

        MediaAuditRecord auditRecord = new MediaAuditRecord();
        auditRecord.setId(IdWorker.getId());
        auditRecord.setMediaArticleId(article.getId());
        auditRecord.setAuditResult(MediaArticleStatus.REJECTED.name());
        auditRecord.setAuditReason(reason);
        auditRecord.setAuditorId(null);
        mediaAuditRecordMapper.insert(auditRecord);
    }
}
