package com.hmtt.article.consumer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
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
        try {
            consume(objectMapper.readValue(payload, ArticlePublishedEvent.class));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("文章发布事件格式非法", exception);
        }
    }

    /** 将事件交给事务服务幂等创建正式文章。 */
    public void consume(ArticlePublishedEvent event) {
        articlePublicationService.publish(event);
    }
}
