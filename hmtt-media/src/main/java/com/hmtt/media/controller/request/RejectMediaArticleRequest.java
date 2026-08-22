package com.hmtt.media.controller.request;

/**
 * 审核员驳回稿件时填写的原因；审核员身份来自可信请求头。
 */
public class RejectMediaArticleRequest {

    private String reason;

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
