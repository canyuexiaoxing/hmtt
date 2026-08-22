package com.hmtt.gateway.security;

/**
 * 用户服务未能提供当前用户角色时抛出。
 */
public class UserRoleUnavailableException extends RuntimeException {

    public UserRoleUnavailableException(String message) {
        super(message);
    }

    public UserRoleUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
