package com.hmtt.article.exception;

/**
 * 请求的公开文章不存在或尚未公开时抛出的业务异常。
 */
public class ArticleNotFoundException extends RuntimeException {

    /** 使用可对外展示的错误消息创建异常。 */
    public ArticleNotFoundException(String message) {
        super(message);
    }
}
