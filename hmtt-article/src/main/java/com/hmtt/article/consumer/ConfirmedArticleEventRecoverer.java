package com.hmtt.article.consumer;

import java.time.Duration;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;

/** 将失败事件原始字节可靠保留到失败队列，不向日志或元数据传播异常详情。 */
public class ConfirmedArticleEventRecoverer implements MessageRecoverer {
    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    /** 注入开启 mandatory 和关联确认的模板及有限等待时间。 */
    public ConfirmedArticleEventRecoverer(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
        if (confirmTimeout.isZero() || confirmTimeout.isNegative()) {
            throw new IllegalArgumentException("失败重投确认超时必须为正数");
        }
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    /** 仅在失败副本获得 ACK 且未被退回时允许原消息完成消费。 */
    @Override
    public void recover(Message message, Throwable cause) {
        try {
            Message copy = MessageBuilder.fromClonedMessage(message).build();
            var properties = copy.getMessageProperties();
            // 不传递旧异常头、延迟头及来源 TTL，避免泄漏和失败副本立即过期。
            properties.getHeaders().clear();
            properties.setExpiration(null);
            properties.setUserId(null);
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            properties.setHeader("hmtt-failure-reason", isInvalid(cause) ? "INVALID_EVENT" : "CONSUMPTION_FAILURE");
            properties.setHeader("hmtt-original-exchange", safeName(message.getMessageProperties().getReceivedExchange()));
            properties.setHeader("hmtt-original-routing-key", safeName(message.getMessageProperties().getReceivedRoutingKey()));
            CorrelationData correlation = new CorrelationData();
            rabbitTemplate.send(ArticleMessagingConfiguration.ARTICLE_FAILURE_EXCHANGE,
                    ArticleMessagingConfiguration.ARTICLE_FAILED_ROUTING_KEY, copy, correlation);
            var confirm = correlation.getFuture().get(confirmTimeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
            if (!confirm.isAck() || correlation.getReturned() != null) {
                throw requeue();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw requeue();
        } catch (Exception exception) {
            // 不挂接底层异常：其中可能包含原始消息、SQL 参数或对象路径。
            throw requeue();
        }
    }

    /** 沿包装链识别永久非法事件，且防止异常链循环。 */
    private boolean isInvalid(Throwable cause) {
        var seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Throwable, Boolean>());
        while (cause != null && seen.add(cause)) {
            if (cause instanceof InvalidArticleEventException) return true;
            cause = cause.getCause();
        }
        return false;
    }

    /** 保留 broker 路由名称，过滤控制字符并限制长度。 */
    private String safeName(String name) {
        if (name == null) return "";
        String sanitized = name.replaceAll("[\\p{Cntrl}]", "");
        return sanitized.substring(0, Math.min(sanitized.length(), 255));
    }

    /** 构造不携带敏感上下文的重新入队信号。 */
    private ImmediateRequeueAmqpException requeue() {
        return new ImmediateRequeueAmqpException("失败事件尚未可靠保留，原消息重新入队");
    }
}
