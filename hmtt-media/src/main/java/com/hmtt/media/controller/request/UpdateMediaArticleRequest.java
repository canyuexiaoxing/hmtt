package com.hmtt.media.controller.request;

/**
 * 修改稿件时可由客户端提交的完整可编辑内容；不包含作者身份字段。
 */
public class UpdateMediaArticleRequest {

    private Long channelId;
    private String title;
    private String content;
    private String contentFormat;

    public Long getChannelId() {
        return channelId;
    }

    public void setChannelId(Long channelId) {
        this.channelId = channelId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }
    public String getContentFormat() { return contentFormat; }
    public void setContentFormat(String contentFormat) { this.contentFormat = contentFormat; }
}
