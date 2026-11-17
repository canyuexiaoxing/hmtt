package com.hmtt.media.outbox;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.media.domain.OutboxEventStatus;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import com.hmtt.model.event.ArticlePublishedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.BindingBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证 Outbox 投递器只在 RabbitMQ 确认接收后标记事件为已发布。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.datasource.url=jdbc:mysql://localhost:3306/hmtt_media_test?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=hmtt",
                "spring.datasource.password=hmtt123456",
                "spring.rabbitmq.host=localhost",
                "spring.rabbitmq.port=5672",
                "spring.rabbitmq.username=hmtt",
                "spring.rabbitmq.password=hmtt123456",
                "spring.rabbitmq.publisher-confirm-type=correlated",
                "spring.rabbitmq.publisher-returns=true",
                "spring.rabbitmq.template.mandatory=true",
                "hmtt.media.outbox.fixed-delay-ms=60000"
        }
)
class OutboxEventPublisherTest {

    @Autowired
    private OutboxEventPublisher outboxEventPublisher;

    @Autowired
    private MediaOutboxEventMapper mediaOutboxEventMapper;

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private TopicExchange articleEventExchange;

    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> testEventIds = new ArrayList<>();
    private final List<String> testQueueNames = new ArrayList<>();

    /** 在声明测试队列、发送任何消息前拒绝连接开发 vhost。 */
    @BeforeEach
    void requireIsolatedVirtualHost() {
        assertThat(((CachingConnectionFactory) rabbitTemplate.getConnectionFactory()).getVirtualHost())
                .isEqualTo("hmtt_test");
    }

    @AfterEach
    void cleanUp() {
        if (!testEventIds.isEmpty()) {
            mediaOutboxEventMapper.deleteByIds(testEventIds);
        }
        testQueueNames.forEach(rabbitAdmin::deleteQueue);
    }

    @Test
    void shouldPublishPendingEventAfterRabbitMqConfirms() throws Exception {
        MediaOutboxEvent event = persistPendingEvent();
        String testQueueName = declareTestQueue();

        int publishedCount = outboxEventPublisher.publishDueEvents();

        MediaOutboxEvent publishedEvent = mediaOutboxEventMapper.selectById(event.getId());
        assertThat(publishedCount).isEqualTo(1);
        assertThat(publishedEvent.getStatus()).isEqualTo(OutboxEventStatus.PUBLISHED.name());
        assertThat(publishedEvent.getPublishedTime()).isNotNull();
        Message message = rabbitTemplate.receive(testQueueName, 2000);
        assertThat(message).isNotNull();
        ArticlePublishedEvent received = objectMapper.readValue(message.getBody(), ArticlePublishedEvent.class);
        assertThat(received.eventId()).isEqualTo(event.getId());
        assertThat(received.sourceMediaArticleId()).isEqualTo(event.getAggregateId());
        assertThat(received.authorId()).isNotNull();
    }

    /**
     * 在独立测试 vhost 内使用临时队列验收；交换机副本不会进入开发 vhost。
     */
    private String declareTestQueue() {
        String queueName = "hmtt.test.outbox." + IdWorker.getId();
        Queue queue = new Queue(queueName, false, false, true);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue)
                .to(articleEventExchange)
                .with(OutboxMessagingConfiguration.ARTICLE_PUBLISHED_ROUTING_KEY));
        testQueueNames.add(queueName);
        return queueName;
    }

    /** 创建一条符合当前投递条件的测试事件。 */
    private MediaOutboxEvent persistPendingEvent() throws Exception {
        MediaOutboxEvent event = new MediaOutboxEvent();
        event.setId(IdWorker.getId());
        event.setAggregateId(IdWorker.getId());
        event.setEventType("hmtt.article.published");
        event.setPayload(objectMapper.writeValueAsString(new ArticlePublishedEvent(
                event.getId(), event.getAggregateId(), 2001L, 1L,
                "隔离环境投递测试", "用于验证完整消息契约和 broker 确认。", LocalDateTime.now())));
        event.setStatus(OutboxEventStatus.PENDING.name());
        event.setRetryCount(0);
        event.setNextRetryTime(LocalDateTime.now().minusSeconds(1));
        mediaOutboxEventMapper.insert(event);
        testEventIds.add(event.getId());
        return event;
    }
}
