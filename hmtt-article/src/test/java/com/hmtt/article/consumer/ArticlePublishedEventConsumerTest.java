package com.hmtt.article.consumer;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.hmtt.article.domain.entity.ArticleInfo;
import com.hmtt.article.mapper.ArticleInfoMapper;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证文章发布事件重复送达时，公开文章只会被创建一次。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ArticlePublishedEventConsumerTest {

    @Autowired
    private ArticlePublishedEventConsumer articlePublishedEventConsumer;

    @Autowired
    private ArticleInfoMapper articleInfoMapper;

    private final List<Long> sourceMediaArticleIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!sourceMediaArticleIds.isEmpty()) {
            articleInfoMapper.delete(
                    new LambdaQueryWrapper<ArticleInfo>()
                            .in(ArticleInfo::getSourceMediaArticleId, sourceMediaArticleIds)
            );
        }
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
