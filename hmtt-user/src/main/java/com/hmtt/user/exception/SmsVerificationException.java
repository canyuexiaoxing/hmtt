package com.hmtt.user.exception;

/**
 * 短信验证码发送或校验失败时的业务异常。
 */
public class SmsVerificationException extends RuntimeException {

    public SmsVerificationException(String message) {
        super(message);
    }
}
