package com.hmtt.user.exception;

/**
 * 短信验证码发送过于频繁时抛出的异常。
 */
public class SmsCodeRateLimitException extends SmsVerificationException {

    public SmsCodeRateLimitException(String message) {
        super(message);
    }
}
