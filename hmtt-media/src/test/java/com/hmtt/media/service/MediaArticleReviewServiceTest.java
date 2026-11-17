package com.hmtt.media.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.media.domain.MediaArticleStatus;
import com.hmtt.media.domain.OutboxEventStatus;
import com.hmtt.media.domain.dto.ReviewMediaArticleCommand;
import com.hmtt.media.domain.entity.MediaArticle;
import com.hmtt.media.domain.entity.MediaAuditRecord;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaArticleMapper;
import com.hmtt.media.mapper.MediaAuditRecordMapper;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import com.hmtt.media.mapper.MediaImageMapper;
import com.hmtt.media.image.MediaImage;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 使用本地 MySQL 验证人工审核与 Outbox 事件的一致性。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.datasource.url=jdbc:mysql://localhost:3306/hmtt_media_test?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=hmtt",
                "spring.datasource.password=hmtt123456"
        }
)
class MediaArticleReviewServiceTest {

    private static final Long AUTHOR_ID = 2000000000000000001L;
    private static final Long AUDITOR_ID = 9000000000000000001L;

    @Autowired(required = false)
    private MediaArticleReviewService mediaArticleReviewService;

    @Autowired
    private MediaArticleMapper mediaArticleMapper;

    @Autowired
    private MediaAuditRecordMapper mediaAuditRecordMapper;

    @Autowired
    private MediaOutboxEventMapper mediaOutboxEventMapper;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MediaImageMapper mediaImageMapper;

    private final List<Long> testArticleIds = new ArrayList<>();
    private final List<Long> testImageIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!testArticleIds.isEmpty()) {
            mediaOutboxEventMapper.delete(
                    new LambdaQueryWrapper<MediaOutboxEvent>()
                            .in(MediaOutboxEvent::getAggregateId, testArticleIds)
            );
            mediaAuditRecordMapper.delete(
                    new LambdaQueryWrapper<MediaAuditRecord>()
                            .in(MediaAuditRecord::getMediaArticleId, testArticleIds)
            );
            mediaArticleMapper.deleteByIds(testArticleIds);
        }
        if (!testImageIds.isEmpty()) {
            mediaImageMapper.deleteByIds(testImageIds);
        }
    }

    @Test
    void shouldRejectPendingArticleAndRecordManualReason() {
        assertThat(mediaArticleReviewService).isNotNull();
        MediaArticle article = persistPendingArticle();

        mediaArticleReviewService.reject(AUDITOR_ID, article.getId(), rejectCommand());

        MediaArticle rejectedArticle = mediaArticleMapper.selectById(article.getId());
        assertThat(rejectedArticle.getStatus()).isEqualTo(MediaArticleStatus.REJECTED.name());
        assertThat(rejectedArticle.getAuditReason()).isEqualTo("内容事实不清，请补充来源");
        MediaAuditRecord record = mediaAuditRecordMapper.selectOne(
                new LambdaQueryWrapper<MediaAuditRecord>()
                        .eq(MediaAuditRecord::getMediaArticleId, article.getId())
                        .eq(MediaAuditRecord::getAuditResult, MediaArticleStatus.REJECTED.name())
        );
        assertThat(record.getAuditorId()).isEqualTo(AUDITOR_ID);
        assertThat(record.getAuditReason()).isEqualTo("内容事实不清，请补充来源");
    }

    @Test
    void shouldApprovePendingArticleAndCreatePendingOutboxEvent() throws Exception {
        assertThat(mediaArticleReviewService).isNotNull();
        MediaArticle article = persistPendingArticle();

        mediaArticleReviewService.approve(AUDITOR_ID, article.getId());

        assertThat(mediaArticleMapper.selectById(article.getId()).getStatus())
                .isEqualTo(MediaArticleStatus.APPROVED.name());
        assertThat(mediaAuditRecordMapper.selectCount(
                new LambdaQueryWrapper<MediaAuditRecord>()
                        .eq(MediaAuditRecord::getMediaArticleId, article.getId())
                        .eq(MediaAuditRecord::getAuditResult, MediaArticleStatus.APPROVED.name())
                        .eq(MediaAuditRecord::getAuditorId, AUDITOR_ID)
        )).isEqualTo(1L);

        MediaOutboxEvent outboxEvent = mediaOutboxEventMapper.selectOne(
                new LambdaQueryWrapper<MediaOutboxEvent>()
                        .eq(MediaOutboxEvent::getAggregateId, article.getId())
                        .eq(MediaOutboxEvent::getEventType, "hmtt.article.published")
        );
        assertThat(outboxEvent.getStatus()).isEqualTo(OutboxEventStatus.PENDING.name());
        JsonNode payload = objectMapper.readTree(outboxEvent.getPayload());
        assertThat(payload.path("sourceMediaArticleId").asLong()).isEqualTo(article.getId());
    }

    /** 审核事件必须保留图片完整快照，并对正文中重复引用的同一图片去重。 */
    @Test
    void shouldIncludeOwnedImageSnapshotInSerializedOutboxEvent() throws Exception {
        MediaImage image = new MediaImage();
        image.setId(IdWorker.getId());
        image.setOwnerId(AUTHOR_ID);
        image.setObjectKey("media/" + AUTHOR_ID + "/" + image.getId());
        image.setContentType("image/png");
        image.setSizeBytes(69L);
        image.setStatus("READY");
        mediaImageMapper.insert(image);
        testImageIds.add(image.getId());
        MediaArticle article = persistPendingArticle();
        article.setContentFormat("RICH_HTML");
        article.setContent("<p>图片正文</p><img data-hmtt-image-id='" + image.getId()
                + "'><img data-hmtt-image-id='" + image.getId() + "'>");
        mediaArticleMapper.updateById(article);

        mediaArticleReviewService.approve(AUDITOR_ID, article.getId());

        MediaOutboxEvent outbox = mediaOutboxEventMapper.selectOne(new LambdaQueryWrapper<MediaOutboxEvent>()
                .eq(MediaOutboxEvent::getAggregateId, article.getId()));
        ArticlePublishedEvent event = objectMapper.readValue(outbox.getPayload(), ArticlePublishedEvent.class);
        assertThat(event.eventId()).isEqualTo(outbox.getId());
        assertThat(event.sourceMediaArticleId()).isEqualTo(article.getId());
        assertThat(event.authorId()).isEqualTo(AUTHOR_ID);
        assertThat(event.contentFormat()).isEqualTo("RICH_HTML");
        assertThat(event.images()).hasSize(1);
        assertThat(event.images().get(0).imageId()).isEqualTo(image.getId());
        assertThat(event.images().get(0).objectKey()).isEqualTo(image.getObjectKey());
        assertThat(event.images().get(0).contentType()).isEqualTo("image/png");
        assertThat(event.images().get(0).sizeBytes()).isEqualTo(69L);
        assertThat(outbox.getStatus()).isEqualTo("PENDING");
    }

    @Test
    void shouldRejectReviewForNonPendingArticle() {
        assertThat(mediaArticleReviewService).isNotNull();
        MediaArticle article = persistArticle(MediaArticleStatus.DRAFT);

        assertThatThrownBy(() -> mediaArticleReviewService.approve(AUDITOR_ID, article.getId()))
                .isInstanceOf(MediaArticleException.class)
                .hasMessage("当前稿件状态不允许人工审核");
    }

    private MediaArticle persistPendingArticle() {
        return persistArticle(MediaArticleStatus.PENDING);
    }

    private MediaArticle persistArticle(MediaArticleStatus status) {
        MediaArticle article = new MediaArticle();
        article.setId(IdWorker.getId());
        article.setAuthorId(AUTHOR_ID);
        article.setChannelId(1L);
        article.setTitle("待审核稿件");
        article.setContent("这是一篇等待人工审核的稿件正文。");
        article.setStatus(status.name());
        article.setVersion(0);
        article.setDeleted(0);
        mediaArticleMapper.insert(article);
        testArticleIds.add(article.getId());
        return article;
    }

    private ReviewMediaArticleCommand rejectCommand() {
        ReviewMediaArticleCommand command = new ReviewMediaArticleCommand();
        command.setReason("内容事实不清，请补充来源");
        return command;
    }
}
