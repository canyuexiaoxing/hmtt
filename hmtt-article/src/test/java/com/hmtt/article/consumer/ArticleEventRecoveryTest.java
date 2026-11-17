package com.hmtt.article.consumer;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.aopalliance.intercept.MethodInterceptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerEndpoint;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.amqp.RabbitAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 验证生产重试 advice、确认式失败重投和 Boot 监听属性的组合行为。 */
class ArticleEventRecoveryTest {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class))
            .withUserConfiguration(ArticleMessagingConfiguration.class)
            .withBean(RabbitTemplate.class, () -> rabbit)
            .withPropertyValues("spring.rabbitmq.listener.simple.auto-startup=false",
                    "hmtt.article.consumer.failure-confirm-timeout-ms=20");

    /** 成功重投保留原始字节，强制持久化，且不污染原消息或泄漏异常细节。 */
    @Test
    void confirmsPersistentCopyWithSafeMetadata() {
        confirm("ack");
        context.run(ctx -> {
            MessageRecoverer recoverer = recoverer(ctx);
            Message original = message();
            recoverer.recover(original, new IllegalStateException("secret/object/path"));
            var sent = org.mockito.ArgumentCaptor.forClass(Message.class);
            verify(rabbit).send(eq("hmtt.article.failures"), eq("article.published.failed"), sent.capture(), any(CorrelationData.class));
            Message copy = sent.getValue();
            assertThat(copy).isNotSameAs(original);
            assertThat(copy.getBody()).containsExactly(original.getBody());
            assertThat(copy.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
            assertThat(copy.getMessageProperties().getMessageId()).isEqualTo("event-42");
            assertThat(copy.getMessageProperties().getExpiration()).isNull();
            assertThat(copy.getMessageProperties().getHeaders()).containsOnly(
                    entry("hmtt-failure-reason", "CONSUMPTION_FAILURE"),
                    entry("hmtt-original-exchange", "hmtt.article.events"),
                    entry("hmtt-original-routing-key", "article.published"));
            assertThat(original.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.NON_PERSISTENT);
            assertThat(original.getMessageProperties().getHeaders()).containsKey("untrusted");
        });
    }

    /** ACK 不足以证明路由成功，return、NACK、超时和发送异常均必须请求原消息重新入队。 */
    @ParameterizedTest
    @ValueSource(strings = {"nack", "return", "timeout", "send-error", "future-error"})
    void requeuesWhenFailurePublicationIsNotConfirmed(String outcome) {
        confirm(outcome);
        context.run(ctx -> {
            MessageRecoverer recoverer = recoverer(ctx);
            assertThatThrownBy(() -> recoverer.recover(message(), new IllegalStateException("secret")))
                    .isInstanceOf(ImmediateRequeueAmqpException.class)
                    .hasNoCause().hasMessageNotContaining("secret");
        });
    }

    /** 短暂失败在第三次执行成功，不进入失败队列。 */
    @Test
    void retriesTransientFailureThenSucceeds() {
        context.run(ctx -> {
            AtomicInteger calls = new AtomicInteger();
            MessageListener listener = advised(ctx, msg -> {
                if (calls.incrementAndGet() < 3) throw new IllegalStateException("temporary");
            });
            listener.onMessage(message());
            assertThat(calls).hasValue(3);
            verify(rabbit, never()).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        });
    }

    /** 暂时失败耗尽三次后仅重投一次。 */
    @Test
    void recoversAfterThreeFailedAttempts() {
        confirm("ack");
        context.run(ctx -> {
            AtomicInteger calls = new AtomicInteger();
            advised(ctx, msg -> { calls.incrementAndGet(); throw new IllegalStateException("temporary"); })
                    .onMessage(message());
            assertThat(calls).hasValue(3);
            verify(rabbit, times(1)).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        });
    }

    /** 包装后的永久契约异常也不重试，直接交给失败保留器。 */
    @Test
    void doesNotRetryWrappedInvalidEvent() {
        confirm("ack");
        context.run(ctx -> {
            AtomicInteger calls = new AtomicInteger();
            advised(ctx, msg -> {
                calls.incrementAndGet();
                throw new IllegalStateException(new InvalidArticleEventException());
            }).onMessage(message());
            assertThat(calls).hasValue(1);
            var sent = org.mockito.ArgumentCaptor.forClass(Message.class);
            verify(rabbit).send(anyString(), anyString(), sent.capture(), any(CorrelationData.class));
            assertThat(sent.getValue().getMessageProperties().getHeader("hmtt-failure-reason").toString())
                    .isEqualTo("INVALID_EVENT");
        });
    }

    /** 默认工厂保留 Boot 的禁止自动启动设置，并用安全异常替换底层错误日志入口。 */
    @Test
    void preservesBootAutoStartupAndSanitizesErrorHandler() {
        context.run(ctx -> {
            var factory = ctx.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            var endpoint = new SimpleRabbitListenerEndpoint();
            endpoint.setId("unit");
            endpoint.setQueueNames("unit");
            endpoint.setMessageListener(msg -> { });
            var container = factory.createListenerContainer(endpoint);
            assertThat(container.isAutoStartup()).isFalse();
            assertThatThrownBy(() -> container.getErrorHandler().handleError(new RuntimeException("secret/object/path")))
                    .isInstanceOf(org.springframework.amqp.rabbit.support.ListenerExecutionFailedException.class)
                    .hasCauseInstanceOf(ImmediateRequeueAmqpException.class)
                    .hasMessageNotContaining("secret");
            Queue business = ctx.getBean("articlePublishedQueue", Queue.class);
            assertThat(business.isDurable()).isTrue();
            assertThat(business.getArguments()).isEmpty();
            Queue failed = ctx.getBean("articleFailedQueue", Queue.class);
            assertThat(failed.isDurable()).isTrue();
            assertThat(failed.isAutoDelete()).isFalse();
        });
    }

    /** 从实际配置取得恢复器，缺失配置时以断言失败报告。 */
    private MessageRecoverer recoverer(org.springframework.context.ApplicationContext ctx) {
        assertThat(ctx.getBeansOfType(MessageRecoverer.class)).hasSize(1);
        return ctx.getBean(MessageRecoverer.class);
    }

    /** 使用真实生产 advice 包装普通监听器，不启动 broker 或数据库。 */
    private MessageListener advised(org.springframework.context.ApplicationContext ctx, MessageListener target) {
        assertThat(ctx.containsBean("articleEventRetryAdvice")).isTrue();
        Delivery invocation = (channel, message) -> target.onMessage(message);
        ProxyFactory proxy = new ProxyFactory(invocation);
        proxy.addAdvice(ctx.getBean("articleEventRetryAdvice", MethodInterceptor.class));
        Delivery advised = (Delivery) proxy.getProxy();
        return message -> advised.deliver(null, message);
    }

    /** 与监听容器 advice 的通道、消息参数布局一致。 */
    public interface Delivery {
        /** 调用一次消息处理。 */
        void deliver(com.rabbitmq.client.Channel channel, Message message);
    }

    /** 构造含不可信头和到期时间的原始消息以检验失败保留的安全边界。 */
    private Message message() {
        MessageProperties properties = new MessageProperties();
        properties.setReceivedExchange("hmtt.article.events");
        properties.setReceivedRoutingKey("article.published");
        properties.setDeliveryMode(MessageDeliveryMode.NON_PERSISTENT);
        properties.setMessageId("event-42");
        properties.setExpiration("1");
        properties.setHeader("untrusted", "secret/object/path");
        return new Message("raw-secret".getBytes(StandardCharsets.UTF_8), properties);
    }

    /** 模拟 broker 的独立确认结果，不访问网络。 */
    private void confirm(String outcome) {
        doAnswer(invocation -> {
            CorrelationData data = invocation.getArgument(3);
            if (outcome.equals("send-error")) throw new IllegalStateException("secret");
            if (outcome.equals("return")) data.setReturned(new ReturnedMessage(invocation.getArgument(2),
                    312, "NO_ROUTE", "hmtt.article.failures", "article.published.failed"));
            if (outcome.equals("future-error")) data.getFuture().completeExceptionally(new IllegalStateException("secret"));
            else if (!outcome.equals("timeout")) data.getFuture().complete(new CorrelationData.Confirm(!outcome.equals("nack"), "secret"));
            return null;
        }).when(rabbit).send(anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }
}
