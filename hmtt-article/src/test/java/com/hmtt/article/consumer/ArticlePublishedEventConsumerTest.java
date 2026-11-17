package com.hmtt.article.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.article.mapper.ArticleImageMapper;
import com.hmtt.article.image.ArticleImage;
import com.hmtt.model.event.PublishedImage;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

/**
 * 验证文章发布事件重复送达时，公开文章只会被创建一次。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ArticlePublishedEventConsumerTest {

    @Autowired
    private ArticlePublishedEventConsumer articlePublishedEventConsumer;

    @Autowired
    private ArticleInfoMapper articleInfoMapper;

    @MockitoSpyBean
    private ArticleImageMapper articleImageMapper;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> sourceMediaArticleIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!sourceMediaArticleIds.isEmpty()) {
            for (Long sourceId : sourceMediaArticleIds) {
                Long articleId = articleInfoMapper.findIdBySource(sourceId);
                if (articleId != null) {
                    articleImageMapper.delete(new LambdaQueryWrapper<ArticleImage>()
                            .eq(ArticleImage::getArticleId, articleId));
                }
            }
            articleInfoMapper.delete(
                    new LambdaQueryWrapper<ArticleInfo>()
                            .in(ArticleInfo::getSourceMediaArticleId, sourceMediaArticleIds)
            );
        }
    }

    @Test
    void shouldRestoreImageAssociationAfterDuplicateDelivery() throws Exception {
        Long sourceId = IdWorker.getId();
        Long imageId = IdWorker.getId();
        sourceMediaArticleIds.add(sourceId);
        ArticlePublishedEvent event = new ArticlePublishedEvent(IdWorker.getId(), sourceId, 2001L, 1L,
                "富文本测试", "<p><img data-hmtt-image-id='" + imageId + "'></p>", LocalDateTime.now(),
                "RICH_HTML", List.of(new PublishedImage(imageId, "media/2001/" + imageId, "image/png", 8)));
        String json = objectMapper.writeValueAsString(event);
        articlePublishedEventConsumer.consume(json);
        Long articleId = articleInfoMapper.findIdBySource(sourceId);
        articleImageMapper.delete(new LambdaQueryWrapper<ArticleImage>()
                .eq(ArticleImage::getArticleId, articleId));
        articlePublishedEventConsumer.consume(json);
        articlePublishedEventConsumer.consume(json);
        assertThat(articleInfoMapper.selectCount(new LambdaQueryWrapper<ArticleInfo>()
                .eq(ArticleInfo::getSourceMediaArticleId, sourceId))).isEqualTo(1);
        assertThat(articleImageMapper.selectCount(new LambdaQueryWrapper<ArticleImage>()
                .eq(ArticleImage::getArticleId, articleId))).isEqualTo(1);
        assertThat(articleImageMapper.findPublished(imageId)).isNotNull();
        ArticleImage image = articleImageMapper.findPublished(imageId);
        assertThat(image.getObjectKey()).isEqualTo("media/2001/" + imageId);
        assertThat(image.getContentType()).isEqualTo("image/png");
        assertThat(image.getSizeBytes()).isEqualTo(8L);
        assertThat(articleInfoMapper.selectById(articleId).getContentFormat()).isEqualTo("RICH_HTML");
    }

    /** 原始 JSON 发布时，文章已插入但图片写入失败，整个发布事务必须回滚。 */
    @Test
    void shouldRollbackArticleWhenImageInsertFails() throws Exception {
        Long sourceId = IdWorker.getId();
        Long imageId = IdWorker.getId();
        sourceMediaArticleIds.add(sourceId);
        ArticlePublishedEvent event = new ArticlePublishedEvent(IdWorker.getId(), sourceId, 2001L, 1L,
                "回滚测试", "<p>正文</p>", LocalDateTime.now(), "RICH_HTML",
                List.of(new PublishedImage(imageId, "test/transaction/image", "image/png", 8)));
        String json = objectMapper.writeValueAsString(event);
        doAnswer(invocation -> {
            // 在事务内部确认文章已写入，避免将提前失败误判为回滚成功。
            assertThat(articleInfoMapper.findIdBySource(sourceId)).isNotNull();
            throw new IllegalStateException("测试图片写入失败");
        }).when(articleImageMapper).insertIfAbsent(argThat(image -> image != null && imageId.equals(image.getImageId())));

        assertThatThrownBy(() -> articlePublishedEventConsumer.consume(json))
                .isInstanceOf(IllegalStateException.class).hasMessage("测试图片写入失败");
        assertThat(articleInfoMapper.findIdBySource(sourceId)).isNull();
        assertThat(articleImageMapper.selectCount(new LambdaQueryWrapper<ArticleImage>()
                .eq(ArticleImage::getImageId, imageId))).isZero();
    }

    @Test
    void shouldReadOldEventWithoutFormatOrImages() throws Exception {
        Long sourceId = IdWorker.getId();
        sourceMediaArticleIds.add(sourceId);
        String json = """
                {"eventId":1,"sourceMediaArticleId":%d,"authorId":2001,"channelId":1,
                 "title":"legacy","content":"<b>literal</b>","publishedTime":"2026-09-26T10:00:00"}
                """.formatted(sourceId);
        articlePublishedEventConsumer.consume(json);
        ArticleInfo article = articleInfoMapper.selectById(articleInfoMapper.findIdBySource(sourceId));
        assertThat(article.getContentFormat()).isEqualTo("PLAIN_TEXT");
        assertThat(articleImageMapper.selectCount(new LambdaQueryWrapper<ArticleImage>()
                .eq(ArticleImage::getArticleId, article.getId()))).isZero();
    }

    @Test
    void shouldCreateOnlyOnePublicArticleWhenEventIsDeliveredTwice() {
        ArticlePublishedEvent event = publishedEvent();

        articlePublishedEventConsumer.consume(event);
        articlePublishedEventConsumer.consume(event);

        assertThat(articleInfoMapper.selectCount(
                new LambdaQueryWrapper<ArticleInfo>()
                        .eq(ArticleInfo::getSourceMediaArticleId, event.sourceMediaArticleId())
        )).isEqualTo(1L);
    }

    /** 创建包含公开文章全部必要字段的测试事件。 */
    private ArticlePublishedEvent publishedEvent() {
        long sourceMediaArticleId = 8800000000000000001L;
        sourceMediaArticleIds.add(sourceMediaArticleId);
        return new ArticlePublishedEvent(
                8900000000000000001L,
                sourceMediaArticleId,
                2000000000000000001L,
                1L,
                "重复投递测试文章",
                "用于验证消息重复投递时仍然幂等创建公开文章的正文。",
                LocalDateTime.now()
        );
    }
}
