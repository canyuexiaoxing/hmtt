package com.hmtt.media.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 作者在自媒体后台维护的稿件，对应 media_article 表。
 */
@TableName("media_article")
public class MediaArticle {

    @TableId
    private Long id;
    private Long authorId;
    private Long channelId;
    private String title;
    private String content;
    private String contentFormat;
    private String status;
    private LocalDateTime submitTime;
    private LocalDateTime auditTime;
    private String auditReason;
    private Integer version;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
    private Integer deleted;

    /** 获取稿件 ID。 */
    public Long getId() { return id; }
    /** 设置稿件 ID。 */
    public void setId(Long id) { this.id = id; }
    /** 获取作者用户 ID。 */
    public Long getAuthorId() { return authorId; }
    /** 设置作者用户 ID。 */
    public void setAuthorId(Long authorId) { this.authorId = authorId; }
    /** 获取频道 ID。 */
    public Long getChannelId() { return channelId; }
    /** 设置频道 ID。 */
    public void setChannelId(Long channelId) { this.channelId = channelId; }
    /** 获取稿件标题。 */
    public String getTitle() { return title; }
    /** 设置稿件标题。 */
    public void setTitle(String title) { this.title = title; }
    /** 获取稿件正文。 */
    public String getContent() { return content; }
    /** 设置稿件正文。 */
    public void setContent(String content) { this.content = content; }
    public String getContentFormat() { return contentFormat; }
    public void setContentFormat(String contentFormat) { this.contentFormat = contentFormat; }
    /** 获取当前稿件状态。 */
    public String getStatus() { return status; }
    /** 设置当前稿件状态。 */
    public void setStatus(String status) { this.status = status; }
    /** 获取提交审核时间。 */
    public LocalDateTime getSubmitTime() { return submitTime; }
    /** 设置提交审核时间。 */
    public void setSubmitTime(LocalDateTime submitTime) { this.submitTime = submitTime; }
    /** 获取最近审核时间。 */
    public LocalDateTime getAuditTime() { return auditTime; }
    /** 设置最近审核时间。 */
    public void setAuditTime(LocalDateTime auditTime) { this.auditTime = auditTime; }
    /** 获取最近审核原因。 */
    public String getAuditReason() { return auditReason; }
    /** 设置最近审核原因。 */
    public void setAuditReason(String auditReason) { this.auditReason = auditReason; }
    /** 获取并发更新版本号。 */
    public Integer getVersion() { return version; }
    /** 设置并发更新版本号。 */
    public void setVersion(Integer version) { this.version = version; }
    /** 获取创建时间。 */
    public LocalDateTime getCreatedTime() { return createdTime; }
    /** 设置创建时间。 */
    public void setCreatedTime(LocalDateTime createdTime) { this.createdTime = createdTime; }
    /** 获取最后更新时间。 */
    public LocalDateTime getUpdatedTime() { return updatedTime; }
    /** 设置最后更新时间。 */
    public void setUpdatedTime(LocalDateTime updatedTime) { this.updatedTime = updatedTime; }
    /** 获取逻辑删除标记。 */
    public Integer getDeleted() { return deleted; }
    /** 设置逻辑删除标记。 */
    public void setDeleted(Integer deleted) { this.deleted = deleted; }
}
