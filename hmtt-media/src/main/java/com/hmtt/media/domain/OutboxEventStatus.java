package com.hmtt.media.domain;

/**
 * Outbox 消息的本地投递状态。
 */
public enum OutboxEventStatus {
    PENDING,
    PROCESSING,
    PUBLISHED,
    FAILED
}
