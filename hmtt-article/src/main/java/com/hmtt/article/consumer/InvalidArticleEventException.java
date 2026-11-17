package com.hmtt.article.consumer;

/** 表示无法通过重试修复的事件契约错误，只携带固定安全描述。 */
public class InvalidArticleEventException extends IllegalArgumentException {
    /** 创建不包含消息正文或底层异常的契约错误。 */
    public InvalidArticleEventException() {
        super("文章发布事件格式或必填字段非法");
    }
}
