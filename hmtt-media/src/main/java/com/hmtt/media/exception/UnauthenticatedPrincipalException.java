package com.hmtt.media.exception;

/**
 * 当前请求没有可供媒体服务信任的网关身份头。
 */
public class UnauthenticatedPrincipalException extends RuntimeException {

    public UnauthenticatedPrincipalException(String message) {
        super(message);
    }
}
