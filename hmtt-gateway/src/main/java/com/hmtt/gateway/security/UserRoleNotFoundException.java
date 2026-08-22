package com.hmtt.gateway.security;

/**
 * 当前登录会话关联的用户已不可用时抛出。
 */
public class UserRoleNotFoundException extends RuntimeException {

    public UserRoleNotFoundException() {
        super("用户不存在或不可用");
    }
}
