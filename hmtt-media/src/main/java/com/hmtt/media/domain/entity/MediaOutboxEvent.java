package com.hmtt.media.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 与业务事务一同提交、等待异步投递到消息队列的可靠事件。
 */
@TableName("media_outbox_event")
public class MediaOutboxEvent {

    @TableId
    private Long id;
    private Long aggregateId;
    private String eventType;
    private String payload;
    private String status;
    private Integer retryCount;
    private LocalDateTime nextRetryTime;
    private LocalDateTime lockedUntil;
    private String lastError;
    private LocalDateTime publishedTime;

    /** 获取 Outbox 事件 ID。 */
    public Long getId() { return id; }
    /** 设置 Outbox 事件 ID。 */
    public void setId(Long id) { this.id = id; }
    /** 获取关联的稿件 ID。 */
    public Long getAggregateId() { return aggregateId; }
    /** 设置关联的稿件 ID。 */
    public void setAggregateId(Long aggregateId) { this.aggregateId = aggregateId; }
    /** 获取事件类型。 */
    public String getEventType() { return eventType; }
    /** 设置事件类型。 */
    public void setEventType(String eventType) { this.eventType = eventType; }
    /** 获取 JSON 格式的事件负载。 */
    public String getPayload() { return payload; }
    /** 设置 JSON 格式的事件负载。 */
    public void setPayload(String payload) { this.payload = payload; }
    /** 获取本地投递状态。 */
    public String getStatus() { return status; }
    /** 设置本地投递状态。 */
    public void setStatus(String status) { this.status = status; }
    /** 获取已经尝试投递的次数。 */
    public Integer getRetryCount() { return retryCount; }
    /** 设置已经尝试投递的次数。 */
    public void setRetryCount(Integer retryCount) { this.retryCount = retryCount; }
    /** 获取下一次允许投递的时间。 */
    public LocalDateTime getNextRetryTime() { return nextRetryTime; }
    /** 设置下一次允许投递的时间。 */
    public void setNextRetryTime(LocalDateTime nextRetryTime) { this.nextRetryTime = nextRetryTime; }
    /** 获取当前投递实例持有事件锁的截止时间。 */
    public LocalDateTime getLockedUntil() { return lockedUntil; }
    /** 设置当前投递实例持有事件锁的截止时间。 */
    public void setLockedUntil(LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; }
    /** 获取最近一次投递失败的简要原因。 */
    public String getLastError() { return lastError; }
    /** 设置最近一次投递失败的简要原因。 */
    public void setLastError(String lastError) { this.lastError = lastError; }
    /** 获取消息成功投递的时间。 */
    public LocalDateTime getPublishedTime() { return publishedTime; }
    /** 设置消息成功投递的时间。 */
    public void setPublishedTime(LocalDateTime publishedTime) { this.publishedTime = publishedTime; }
}
