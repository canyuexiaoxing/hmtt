package com.hmtt.media.outbox;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.hmtt.media.domain.OutboxEventStatus;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import org.springframework.amqp.core.BindingBuilder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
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

    private final List<Long> testEventIds = new ArrayList<>();
    private final List<String> testQueueNames = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        if (!testEventIds.isEmpty()) {
            mediaOutboxEventMapper.deleteByIds(testEventIds);
        }
        testQueueNames.forEach(rabbitAdmin::deleteQueue);
    }

    @Test
    void shouldPublishPendingEventAfterRabbitMqConfirms() {
        MediaOutboxEvent event = persistPendingEvent();
        String testQueueName = declareTestQueue();

        int publishedCount = outboxEventPublisher.publishDueEvents();

        MediaOutboxEvent publishedEvent = mediaOutboxEventMapper.selectById(event.getId());
        assertThat(publishedCount).isEqualTo(1);
        assertThat(publishedEvent.getStatus()).isEqualTo(OutboxEventStatus.PUBLISHED.name());
        assertThat(publishedEvent.getPublishedTime()).isNotNull();
        Message message = rabbitTemplate.receive(testQueueName, 2000);
        assertThat(message).isNotNull();
    }

    /**
     * 使用测试专用自动删除队列验收消息，避免运行中的 article 服务抢走业务队列消息。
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
    private MediaOutboxEvent persistPendingEvent() {
        MediaOutboxEvent event = new MediaOutboxEvent();
        event.setId(IdWorker.getId());
        event.setAggregateId(IdWorker.getId());
        event.setEventType("hmtt.article.published");
        event.setPayload("{\"eventId\":1,\"sourceMediaArticleId\":1}");
        event.setStatus(OutboxEventStatus.PENDING.name());
        event.setRetryCount(0);
        event.setNextRetryTime(LocalDateTime.now().minusSeconds(1));
        mediaOutboxEventMapper.insert(event);
        testEventIds.add(event.getId());
        return event;
    }
}
