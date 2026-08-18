package com.hmtt.media.exception;

/**
 * 稿件不存在、越权或状态不允许等可预期业务错误。
 */
public class MediaArticleException extends RuntimeException {

    /** 使用可返回给调用方的业务提示创建异常。 */
    public MediaArticleException(String message) {
        super(message);
    }
}
