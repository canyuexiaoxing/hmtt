package com.hmtt.user.security;

import java.time.Instant;
import java.util.UUID;

/**
 * 一个设备或浏览器会话在 Redis 中保存的状态。
 */
public record LoginSession(
        UUID sessionId,
        Long userId,
        String refreshTokenHash,
        Instant createdAt,
        Instant expiresAt
) {
}
