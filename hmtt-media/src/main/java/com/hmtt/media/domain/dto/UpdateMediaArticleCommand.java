package com.hmtt.media.domain.dto;

/**
 * 作者修改草稿时提交的完整可编辑内容。
 */
public class UpdateMediaArticleCommand {

    private Long channelId;
    private String title;
    private String content;
    private String contentFormat;

    /** 获取修改后的频道 ID。 */
    public Long getChannelId() { return channelId; }

    /** 设置修改后的频道 ID。 */
    public void setChannelId(Long channelId) { this.channelId = channelId; }

    /** 获取修改后的标题。 */
    public String getTitle() { return title; }

    /** 设置修改后的标题。 */
    public void setTitle(String title) { this.title = title; }

    /** 获取修改后的正文。 */
    public String getContent() { return content; }

    /** 设置修改后的正文。 */
    public void setContent(String content) { this.content = content; }
    public String getContentFormat() { return contentFormat; }
    public void setContentFormat(String contentFormat) { this.contentFormat = contentFormat; }
}
