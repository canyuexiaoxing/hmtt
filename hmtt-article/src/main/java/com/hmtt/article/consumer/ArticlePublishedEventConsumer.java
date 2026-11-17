package com.hmtt.article.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.hmtt.article.service.ArticlePublicationService;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** 消费自媒体服务发出的公开文章发布事件。 */
@Component
public class ArticlePublishedEventConsumer {

    private final ObjectMapper objectMapper;
    private final ArticlePublicationService articlePublicationService;

    /** 注入 JSON 解析器和公开文章发布服务。 */
    public ArticlePublishedEventConsumer(ObjectMapper objectMapper,
                                         ArticlePublicationService articlePublicationService) {
        this.objectMapper = objectMapper;
        this.articlePublicationService = articlePublicationService;
    }

    /** 接收 RabbitMQ 原始消息并反序列化为事件契约。 */
    @RabbitListener(queues = ArticleMessagingConfiguration.ARTICLE_PUBLISHED_QUEUE)
    public void consume(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new InvalidArticleEventException();
        }
        try {
            ArticlePublishedEvent event = objectMapper.readerFor(ArticlePublishedEvent.class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                    .readValue(payload);
            consume(event);
        } catch (JsonProcessingException exception) {
            throw new InvalidArticleEventException();
        }
    }

    /** 将事件交给事务服务幂等创建正式文章。 */
    public void consume(ArticlePublishedEvent event) {
        if (event == null || !positive(event.eventId()) || !positive(event.sourceMediaArticleId())
                || !positive(event.authorId()) || !positive(event.channelId())
                || event.title() == null || event.title().isBlank()
                || event.content() == null || event.content().isBlank() || event.publishedTime() == null) {
            throw new InvalidArticleEventException();
        }
        articlePublicationService.publish(event);
    }

    /** 检查跨服务标识是否为正数。 */
    private boolean positive(Long value) {
        return value != null && value > 0;
    }
}
