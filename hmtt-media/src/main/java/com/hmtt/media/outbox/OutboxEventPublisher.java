package com.hmtt.media.outbox;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.hmtt.media.domain.OutboxEventStatus;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 将本地 Outbox 事件可靠投递到 RabbitMQ 的后台任务。
 */
@Service
public class OutboxEventPublisher {

    private final MediaOutboxEventMapper mediaOutboxEventMapper;
    private final RabbitTemplate rabbitTemplate;
    private final OutboxPublisherProperties properties;

    /** 注入 Outbox 数据访问、RabbitMQ 客户端和投递参数。 */
    public OutboxEventPublisher(MediaOutboxEventMapper mediaOutboxEventMapper,
                                RabbitTemplate rabbitTemplate,
                                OutboxPublisherProperties properties) {
        this.mediaOutboxEventMapper = mediaOutboxEventMapper;
        this.rabbitTemplate = rabbitTemplate;
        this.properties = properties;
    }

    /** 按固定间隔扫描并投递所有当前到期的事件。 */
    @Scheduled(fixedDelayString = "${hmtt.media.outbox.fixed-delay-ms:1000}")
    public void publishScheduledEvents() {
        publishDueEvents();
    }

    /** 投递一个批次的到期事件，返回最终成功确认的数量。 */
    public int publishDueEvents() {
        LocalDateTime now = LocalDateTime.now();
        List<MediaOutboxEvent> events = findDueEvents(now);
        int publishedCount = 0;
        for (MediaOutboxEvent event : events) {
            if (publishEvent(event, now)) {
                publishedCount++;
            }
        }
        return publishedCount;
    }

    /** 查询待投递事件以及处理锁已过期的遗留事件。 */
    private List<MediaOutboxEvent> findDueEvents(LocalDateTime now) {
        return mediaOutboxEventMapper.selectList(
                new LambdaQueryWrapper<MediaOutboxEvent>()
                        .and(wrapper -> wrapper
                                .and(pending -> pending.eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PENDING.name())
                                        .and(retryTime -> retryTime.isNull(MediaOutboxEvent::getNextRetryTime)
                                                .or()
                                                .le(MediaOutboxEvent::getNextRetryTime, now)))
                                .or(processing -> processing.eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PROCESSING.name())
                                        .le(MediaOutboxEvent::getLockedUntil, now)))
                        .orderByAsc(MediaOutboxEvent::getId)
                        .last("LIMIT " + properties.getBatchSize())
        );
    }

    /** 原子锁定事件，发送并根据 RabbitMQ 确认结果更新其投递状态。 */
    private boolean publishEvent(MediaOutboxEvent event, LocalDateTime now) {
        if (!claim(event, now)) {
            return false;
        }

        try {
            CorrelationData correlationData = new CorrelationData(event.getId().toString());
            rabbitTemplate.convertAndSend(
                    OutboxMessagingConfiguration.ARTICLE_EVENT_EXCHANGE,
                    OutboxMessagingConfiguration.ARTICLE_PUBLISHED_ROUTING_KEY,
                    event.getPayload(),
                    correlationData
            );
            CorrelationData.Confirm confirm = correlationData.getFuture()
                    .get(properties.getConfirmTimeoutSeconds(), TimeUnit.SECONDS);
            if (!confirm.isAck()) {
                markRetry(event, confirm.getReason());
                return false;
            }
            if (correlationData.getReturned() != null) {
                markRetry(event, "RabbitMQ 未找到匹配的消息路由");
                return false;
            }
            markPublished(event.getId());
            return true;
        } catch (Exception exception) {
            markRetry(event, exception.getMessage());
            return false;
        }
    }

    /** 用状态条件更新占用权，防止多个服务实例重复同时发送。 */
    private boolean claim(MediaOutboxEvent event, LocalDateTime now) {
        LocalDateTime lockedUntil = now.plusSeconds(properties.getLockSeconds());
        return mediaOutboxEventMapper.update(
                null,
                new LambdaUpdateWrapper<MediaOutboxEvent>()
                        .eq(MediaOutboxEvent::getId, event.getId())
                        .and(wrapper -> wrapper
                                .eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PENDING.name())
                                .or()
                                .eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PROCESSING.name())
                                .le(MediaOutboxEvent::getLockedUntil, now))
                        .set(MediaOutboxEvent::getStatus, OutboxEventStatus.PROCESSING.name())
                        .set(MediaOutboxEvent::getLockedUntil, lockedUntil)
        ) == 1;
    }

    /** 将已获 RabbitMQ 确认的事件标记为成功，并释放处理锁。 */
    private void markPublished(Long eventId) {
        mediaOutboxEventMapper.update(
                null,
                new LambdaUpdateWrapper<MediaOutboxEvent>()
                        .eq(MediaOutboxEvent::getId, eventId)
                        .eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PROCESSING.name())
                        .set(MediaOutboxEvent::getStatus, OutboxEventStatus.PUBLISHED.name())
                        .set(MediaOutboxEvent::getPublishedTime, LocalDateTime.now())
                        .set(MediaOutboxEvent::getLockedUntil, null)
                        .set(MediaOutboxEvent::getLastError, null)
        );
    }

    /** 记录失败原因并按次数安排重试，超过上限后保留为 FAILED。 */
    private void markRetry(MediaOutboxEvent event, String reason) {
        int retryCount = event.getRetryCount() + 1;
        boolean exhausted = retryCount >= properties.getMaxRetryCount();
        String error = reason == null || reason.isBlank() ? "RabbitMQ 投递失败" : reason;
        mediaOutboxEventMapper.update(
                null,
                new LambdaUpdateWrapper<MediaOutboxEvent>()
                        .eq(MediaOutboxEvent::getId, event.getId())
                        .eq(MediaOutboxEvent::getStatus, OutboxEventStatus.PROCESSING.name())
                        .set(MediaOutboxEvent::getStatus, exhausted ? OutboxEventStatus.FAILED.name() : OutboxEventStatus.PENDING.name())
                        .set(MediaOutboxEvent::getRetryCount, retryCount)
                        .set(MediaOutboxEvent::getNextRetryTime,
                                exhausted ? null : LocalDateTime.now().plusSeconds(properties.getRetryDelaySeconds()))
                        .set(MediaOutboxEvent::getLockedUntil, null)
                        .set(MediaOutboxEvent::getLastError, error.substring(0, Math.min(error.length(), 1000)))
        );
    }
}
