package com.hmtt.user.exception;

/**
 * 用户认证业务异常。
 *
 * <p>用于表示账号不存在、密码错误、账号禁用等可预期的认证失败，
 * 后续由统一异常处理器转换为标准 API 响应。</p>
 */
public class AuthException extends RuntimeException {

    public AuthException(String message) {
        super(message);
    }
}
