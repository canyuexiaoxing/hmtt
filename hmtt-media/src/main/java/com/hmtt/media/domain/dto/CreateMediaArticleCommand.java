package com.hmtt.media.domain.dto;

/**
 * 作者创建草稿时提交的内容。作者 ID 由经过网关认证的当前身份提供，不在此对象中传递。
 */
public class CreateMediaArticleCommand {

    private Long channelId;
    private String title;
    private String content;
    private String contentFormat;

    /** 获取作者选择的频道 ID。 */
    public Long getChannelId() { return channelId; }

    /** 设置作者选择的频道 ID。 */
    public void setChannelId(Long channelId) { this.channelId = channelId; }

    /** 获取草稿标题。 */
    public String getTitle() { return title; }

    /** 设置草稿标题。 */
    public void setTitle(String title) { this.title = title; }

    /** 获取草稿正文。 */
    public String getContent() { return content; }

    /** 设置草稿正文。 */
    public void setContent(String content) { this.content = content; }
    public String getContentFormat() { return contentFormat; }
    public void setContentFormat(String contentFormat) { this.contentFormat = contentFormat; }
}
