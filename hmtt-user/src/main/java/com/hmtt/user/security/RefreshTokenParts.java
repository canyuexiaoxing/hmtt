package com.hmtt.user.security;

import java.util.UUID;

/**
 * Refresh Token 解析结果。
 *
 * <p>会话 ID 仅用于定位 Redis Key；完整 Token 仍是需要保密的凭证。</p>
 */
public record RefreshTokenParts(UUID sessionId, String rawToken) {
}
