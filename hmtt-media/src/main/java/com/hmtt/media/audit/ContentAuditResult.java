package com.hmtt.media.audit;

import java.util.List;

/**
 * 内容规则和敏感词检查的统一结果。
 */
public record ContentAuditResult(List<String> rejectReasons) {

    /** 判断是否存在需要直接驳回的原因。 */
    public boolean shouldReject() {
        return !rejectReasons.isEmpty();
    }

    /** 将多条驳回原因合并为可存储、可展示的文本。 */
    public String formatReasons() {
        return String.join("；", rejectReasons);
    }
}
