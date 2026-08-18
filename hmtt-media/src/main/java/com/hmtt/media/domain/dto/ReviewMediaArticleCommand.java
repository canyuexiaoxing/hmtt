package com.hmtt.media.domain.dto;

/**
 * 管理员人工驳回稿件时填写的审核说明。
 */
public class ReviewMediaArticleCommand {

    private String reason;

    /** 获取管理员填写的驳回原因。 */
    public String getReason() {
        return reason;
    }

    /** 设置管理员填写的驳回原因。 */
    public void setReason(String reason) {
        this.reason = reason;
    }
}
