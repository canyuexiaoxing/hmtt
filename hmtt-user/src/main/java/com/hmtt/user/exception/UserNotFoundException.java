package com.hmtt.user.exception;

/**
 * 表示用户不存在、已禁用或已逻辑删除。
 */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(String message) {
        super(message);
    }
}
