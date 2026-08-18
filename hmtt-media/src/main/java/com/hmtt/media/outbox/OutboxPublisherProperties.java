package com.hmtt.media.outbox;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Outbox 投递器的批次、锁定、重试和确认等待参数。
 */
@ConfigurationProperties(prefix = "hmtt.media.outbox")
public class OutboxPublisherProperties {

    private int batchSize = 50;
    private long lockSeconds = 30;
    private long retryDelaySeconds = 10;
    private int maxRetryCount = 10;
    private long confirmTimeoutSeconds = 5;

    /** 获取单次扫描的最大事件数量。 */
    public int getBatchSize() { return batchSize; }
    /** 设置单次扫描的最大事件数量。 */
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    /** 获取单条事件的处理锁持续时间。 */
    public long getLockSeconds() { return lockSeconds; }
    /** 设置单条事件的处理锁持续时间。 */
    public void setLockSeconds(long lockSeconds) { this.lockSeconds = lockSeconds; }
    /** 获取发送失败后的首次重试间隔。 */
    public long getRetryDelaySeconds() { return retryDelaySeconds; }
    /** 设置发送失败后的首次重试间隔。 */
    public void setRetryDelaySeconds(long retryDelaySeconds) { this.retryDelaySeconds = retryDelaySeconds; }
    /** 获取达到失败状态前的最大尝试次数。 */
    public int getMaxRetryCount() { return maxRetryCount; }
    /** 设置达到失败状态前的最大尝试次数。 */
    public void setMaxRetryCount(int maxRetryCount) { this.maxRetryCount = maxRetryCount; }
    /** 获取等待 RabbitMQ 发布确认的最大秒数。 */
    public long getConfirmTimeoutSeconds() { return confirmTimeoutSeconds; }
    /** 设置等待 RabbitMQ 发布确认的最大秒数。 */
    public void setConfirmTimeoutSeconds(long confirmTimeoutSeconds) { this.confirmTimeoutSeconds = confirmTimeoutSeconds; }
}
