package com.hmtt.article.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.article.service.ArticlePublicationService;
import com.hmtt.model.event.ArticlePublishedEvent;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 仅经显式开关在 hmtt_test 中验证真实确认、消费重试和失败保留，不加载数据库。 */
@EnabledIfSystemProperty(named = "hmtt.article.broker-test", matches = "true")
class ArticleEventBrokerTest {
    private final ArticlePublicationService publication = mock(ArticlePublicationService.class);
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class))
            .withUserConfiguration(ArticleMessagingConfiguration.class)
            .withPropertyValues("spring.rabbitmq.virtual-host=hmtt_test",
                    "spring.rabbitmq.listener.simple.auto-startup=false",
                    "spring.rabbitmq.listener.simple.prefetch=1",
                    "spring.rabbitmq.publisher-confirm-type=correlated",
                    "spring.rabbitmq.publisher-returns=true", "spring.rabbitmq.template.mandatory=true");

    /** 非法消息只消费一次且原样持久保留，后续合法旧消息仍能成功。 */
    @Test
    void quarantinesInvalidJsonThenProcessesValidLegacyMessage() {
        context.run(ctx -> {
            guard(ctx);
            RabbitTemplate rabbit = ctx.getBean(RabbitTemplate.class);
            RabbitAdmin admin = ctx.getBean(RabbitAdmin.class);
            admin.initialize();
            assertFailureQueueEmpty(admin);
            AtomicInteger deliveries = new AtomicInteger();
            ArticlePublishedEventConsumer consumer = consumer();
            String input = declareInput(admin);
            var container = listener(ctx, input, message -> {
                deliveries.incrementAndGet();
                consumer.consume(new String(message.getBody(), StandardCharsets.UTF_8));
            });
            try {
                Message invalid = raw("{broken");
                rabbit.send("", input, invalid);
                Message failed = rabbit.receive(ArticleMessagingConfiguration.ARTICLE_FAILED_QUEUE, 5000);
                assertThat(failed).isNotNull();
                assertThat(failed.getBody()).containsExactly(invalid.getBody());
                assertThat(failed.getMessageProperties().getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
                assertThat(failed.getMessageProperties().getHeader("hmtt-failure-reason").toString()).isEqualTo("INVALID_EVENT");
                assertThat(deliveries).hasValue(1);
                verifyNoInteractions(publication);
                rabbit.send("", input, raw(validJson()));
                verify(publication, timeout(5000)).publish(any(ArticlePublishedEvent.class));
                assertThat(deliveries).hasValue(2);
            } finally {
                container.stop();
                admin.deleteQueue(input);
            }
        });
    }

    /** 真实监听工厂会重试暂时故障，第三次成功后不生成失败副本。 */
    @Test
    void retriesTransientFailureOnRealListener() {
        context.run(ctx -> {
            guard(ctx);
            RabbitAdmin admin = ctx.getBean(RabbitAdmin.class);
            admin.initialize();
            assertFailureQueueEmpty(admin);
            AtomicInteger calls = new AtomicInteger();
            doAnswer(invocation -> {
                if (calls.incrementAndGet() < 3) throw new IllegalStateException("暂时不可用");
                return null;
            }).when(publication).publish(any());
            String input = declareInput(admin);
            var container = listener(ctx, input, message -> consumer().consume(new String(message.getBody(), StandardCharsets.UTF_8)));
            try {
                ctx.getBean(RabbitTemplate.class).send("", input, raw(validJson()));
                verify(publication, timeout(5000).times(3)).publish(any());
                assertThat(calls).hasValue(3);
            } finally {
                container.stop();
                admin.deleteQueue(input);
            }
            assertFailureQueueEmpty(admin);
        });
    }

    /** 真实 broker 的 return 即使伴随 ACK，恢复器仍拒绝确认原消息。 */
    @Test
    void requestsRequeueWhenRealBrokerReturnsFailureCopy() {
        context.run(ctx -> {
            guard(ctx);
            RabbitAdmin admin = ctx.getBean(RabbitAdmin.class);
            admin.initialize();
            RabbitTemplate rabbit = ctx.getBean(RabbitTemplate.class);
            RabbitTemplate unrouteable = spy(rabbit);
            doAnswer(invocation -> {
                rabbit.send(ArticleMessagingConfiguration.ARTICLE_FAILURE_EXCHANGE,
                        "hmtt.test.unrouteable." + UUID.randomUUID(), invocation.getArgument(2), invocation.getArgument(3));
                return null;
            }).when(unrouteable).send(eq(ArticleMessagingConfiguration.ARTICLE_FAILURE_EXCHANGE),
                    eq(ArticleMessagingConfiguration.ARTICLE_FAILED_ROUTING_KEY), any(Message.class), any(CorrelationData.class));
            var recoverer = new ConfirmedArticleEventRecoverer(unrouteable, Duration.ofSeconds(5));
            assertThatThrownBy(() -> recoverer.recover(raw("{broken"), new InvalidArticleEventException()))
                    .isInstanceOf(ImmediateRequeueAmqpException.class).hasNoCause();
        });
    }

    /** 即使容器配置拒绝重新入队，失败副本无路由时原始消息仍会再次投递。 */
    @Test
    void redeliversOriginalWhenFailureCopyIsReturned() {
        context.withPropertyValues("spring.rabbitmq.listener.simple.default-requeue-rejected=false").run(ctx -> {
            guard(ctx);
            RabbitAdmin admin = ctx.getBean(RabbitAdmin.class);
            admin.initialize();
            assertFailureQueueEmpty(admin);
            RabbitTemplate rabbit = ctx.getBean(RabbitTemplate.class);
            RabbitTemplate unrouteable = spy(rabbit);
            doAnswer(invocation -> {
                rabbit.send(ArticleMessagingConfiguration.ARTICLE_FAILURE_EXCHANGE,
                        "hmtt.test.unrouteable." + UUID.randomUUID(), invocation.getArgument(2), invocation.getArgument(3));
                return null;
            }).when(unrouteable).send(eq(ArticleMessagingConfiguration.ARTICLE_FAILURE_EXCHANGE),
                    eq(ArticleMessagingConfiguration.ARTICLE_FAILED_ROUTING_KEY), any(Message.class), any(CorrelationData.class));
            var factory = ctx.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            factory.setAdviceChain(new ArticleMessagingConfiguration().articleEventRetryAdvice(
                    new ConfirmedArticleEventRecoverer(unrouteable, Duration.ofSeconds(5))));
            String input = declareInput(admin);
            AtomicInteger deliveries = new AtomicInteger();
            CountDownLatch redelivered = new CountDownLatch(1);
            var container = listener(ctx, input, message -> {
                if (deliveries.incrementAndGet() == 1) throw new InvalidArticleEventException();
                if (Boolean.TRUE.equals(message.getMessageProperties().getRedelivered())) redelivered.countDown();
            });
            try {
                rabbit.send("", input, raw("{broken"));
                assertThat(redelivered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(deliveries).hasValue(2);
            } finally {
                container.stop();
                admin.deleteQueue(input);
            }
            assertFailureQueueEmpty(admin);
        });
    }

    /** 在任何网络连接之前强制核对连接工厂，绝不回退默认或业务 vhost。 */
    private void guard(org.springframework.context.ApplicationContext ctx) {
        assertThat(ctx.getBean(CachingConnectionFactory.class).getVirtualHost()).isEqualTo("hmtt_test");
    }

    /** 队列非空则停止测试，避免消费其他任务已保留的失败事件。 */
    private void assertFailureQueueEmpty(RabbitAdmin admin) {
        assertThat(admin.getQueueInfo(ArticleMessagingConfiguration.ARTICLE_FAILED_QUEUE)).isNotNull()
                .extracting(QueueInformation::getMessageCount).isEqualTo(0);
    }

    /** 只创建并清理本次运行的独立输入队列。 */
    private String declareInput(RabbitAdmin admin) {
        String name = "hmtt.test.article.input." + UUID.randomUUID();
        admin.declareQueue(new Queue(name, true, false, false));
        return name;
    }

    /** 复用生产默认工厂的 advice 和错误处理，显式启动独立输入队列监听。 */
    private SimpleMessageListenerContainer listener(org.springframework.context.ApplicationContext ctx,
            String input, MessageListener listener) {
        var endpoint = new SimpleRabbitListenerEndpoint();
        endpoint.setId(input);
        endpoint.setQueueNames(input);
        endpoint.setMessageListener(listener);
        var container = ctx.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class)
                .createListenerContainer(endpoint);
        assertThat(container.isAutoStartup()).isFalse();
        container.start();
        return container;
    }

    /** 创建使用真实 JSON 解析器的消费入口。 */
    private ArticlePublishedEventConsumer consumer() {
        return new ArticlePublishedEventConsumer(new ObjectMapper().findAndRegisterModules(), publication);
    }

    /** 创建可追踪的原始消息。 */
    private Message raw(String body) {
        return MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8)).setMessageId(UUID.randomUUID().toString())
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
    }

    /** 旧版契约无需图片和格式字段。 */
    private String validJson() {
        return """
                {"eventId":1,"sourceMediaArticleId":2,"authorId":3,"channelId":1,
                 "title":"测试文章","content":"正文","publishedTime":"2026-11-17T10:00:00"}
                """;
    }
}
