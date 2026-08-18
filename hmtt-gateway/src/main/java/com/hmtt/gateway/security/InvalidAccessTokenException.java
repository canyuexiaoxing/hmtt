package com.hmtt.gateway.security;

/**
 * 表示 Access Token 缺失、格式错误、过期或不符合网关声明约定。
 */
public class InvalidAccessTokenException extends RuntimeException {

    public InvalidAccessTokenException() {
        super("Access Token 无效或已过期");
    }

    public InvalidAccessTokenException(Throwable cause) {
        super("Access Token 无效或已过期", cause);
    }
}
