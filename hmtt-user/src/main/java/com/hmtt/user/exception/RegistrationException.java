package com.hmtt.user.exception;

/**
 * 用户注册过程中出现可预期业务失败时抛出的异常。
 */
public class RegistrationException extends RuntimeException {

    public RegistrationException(String message) {
        super(message);
    }
}
