package com.hmtt.gateway.security;

import java.util.UUID;

/**
 * 网关完成验签后得到的可信身份信息。
 */
public record AuthenticatedPrincipal(Long userId, UUID sessionId) {
}
