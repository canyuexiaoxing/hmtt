package com.hmtt.article.domain.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 面向公众展示的已发布文章。
 */
@TableName("article_info")
public class ArticleInfo {

    @TableId
    private Long id;
    private Long sourceMediaArticleId;
    private Long authorId;
    private Long channelId;
    private String title;
    private String content;
    private String contentFormat;
    private String status;
    private LocalDateTime publishTime;
    private Long readCount;

    /** 获取公开文章 ID。 */
    public Long getId() { return id; }
    /** 设置公开文章 ID。 */
    public void setId(Long id) { this.id = id; }
    /** 获取来源自媒体稿件 ID。 */
    public Long getSourceMediaArticleId() { return sourceMediaArticleId; }
    /** 设置来源自媒体稿件 ID。 */
    public void setSourceMediaArticleId(Long sourceMediaArticleId) { this.sourceMediaArticleId = sourceMediaArticleId; }
    /** 获取作者用户 ID。 */
    public Long getAuthorId() { return authorId; }
    /** 设置作者用户 ID。 */
    public void setAuthorId(Long authorId) { this.authorId = authorId; }
    /** 获取所属频道 ID。 */
    public Long getChannelId() { return channelId; }
    /** 设置所属频道 ID。 */
    public void setChannelId(Long channelId) { this.channelId = channelId; }
    /** 获取文章标题。 */
    public String getTitle() { return title; }
    /** 设置文章标题。 */
    public void setTitle(String title) { this.title = title; }
    /** 获取文章正文。 */
    public String getContent() { return content; }
    /** 设置文章正文。 */
    public void setContent(String content) { this.content = content; }
    public String getContentFormat() { return contentFormat; }
    public void setContentFormat(String contentFormat) { this.contentFormat = contentFormat; }
    /** 获取公开状态。 */
    public String getStatus() { return status; }
    /** 设置公开状态。 */
    public void setStatus(String status) { this.status = status; }
    /** 获取正式发布时间。 */
    public LocalDateTime getPublishTime() { return publishTime; }
    /** 设置正式发布时间。 */
    public void setPublishTime(LocalDateTime publishTime) { this.publishTime = publishTime; }
    /** 获取累计阅读次数。 */
    public Long getReadCount() { return readCount; }
    /** 设置累计阅读次数。 */
    public void setReadCount(Long readCount) { this.readCount = readCount; }
}
