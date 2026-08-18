package com.hmtt.user.security;

import java.time.Instant;
import java.util.UUID;

/**
 * 已验证 Access Token 中允许被认证流程使用的声明。
 */
public record AccessTokenClaims(Long userId, UUID sessionId, Instant issuedAt, Instant expiresAt) {
}
