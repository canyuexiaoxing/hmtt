package com.hmtt.user.security;

import com.hmtt.user.exception.AuthException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * 生成、解析和哈希 Refresh Token。
 */
public class RefreshTokenService {

    private static final int RANDOM_BYTES_LENGTH = 32;
    private static final String INVALID_SESSION_MESSAGE = "登录已失效，请重新登录";

    private final SecureRandom secureRandom = new SecureRandom();

    /**
     * 创建一个可定位会话、但随机部分不可预测的长期凭证。
     *
     * @param sessionId Redis 会话 ID
     * @return {sessionId}.{base64url-random} 格式的 Refresh Token
     */
    public String create(UUID sessionId) {
        byte[] randomBytes = new byte[RANDOM_BYTES_LENGTH];
        secureRandom.nextBytes(randomBytes);
        return sessionId + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
    }

    /**
     * 校验 Refresh Token 的结构并取出会话 ID。
     *
     * @param token 浏览器 Cookie 中携带的 Token
     * @return 解析后的 Token 信息
     */
    public RefreshTokenParts parse(String token) {
        if (token == null || token.isBlank()) {
            throw invalidSession();
        }

        String[] parts = token.split("\\.", -1);
        if (parts.length != 2 || parts[1].isBlank()) {
            throw invalidSession();
        }

        try {
            UUID sessionId = UUID.fromString(parts[0]);
            byte[] randomBytes = Base64.getUrlDecoder().decode(parts[1]);
            if (randomBytes.length < RANDOM_BYTES_LENGTH) {
                throw invalidSession();
            }
            return new RefreshTokenParts(sessionId, token);
        } catch (IllegalArgumentException exception) {
            throw invalidSession();
        }
    }

    /**
     * 计算完整 Refresh Token 的 SHA-256 十六进制摘要，供 Redis 保存。
     *
     * @param token 完整 Refresh Token
     * @return 64 位十六进制 SHA-256 摘要
     */
    public String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("当前 Java 运行环境不支持 SHA-256", exception);
        }
    }

    /**
     * 以常量时间比较候选 Token 与已保存的摘要。
     */
    public boolean matches(String token, String expectedHash) {
        if (expectedHash == null || expectedHash.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(
                hash(token).getBytes(StandardCharsets.US_ASCII),
                expectedHash.getBytes(StandardCharsets.US_ASCII)
        );
    }

    private AuthException invalidSession() {
        return new AuthException(INVALID_SESSION_MESSAGE);
    }
}
