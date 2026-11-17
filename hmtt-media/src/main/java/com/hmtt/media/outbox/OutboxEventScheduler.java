package com.hmtt.media.outbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 按配置启用后台投递；普通自动化测试不注册该调度任务。 */
@Component
@ConditionalOnProperty(prefix = "hmtt.media.outbox", name = "scheduling-enabled",
        havingValue = "true", matchIfMissing = true)
public class OutboxEventScheduler {
    private final OutboxEventPublisher publisher;

    public OutboxEventScheduler(OutboxEventPublisher publisher) {
        this.publisher = publisher;
    }

    /** 扫描到期的 Outbox 事件；手动发布测试直接调用投递器即可。 */
    @Scheduled(fixedDelayString = "${hmtt.media.outbox.fixed-delay-ms:1000}")
    public void publishDueEvents() {
        publisher.publishDueEvents();
    }
}
