package com.hmtt.gateway.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * 只读校验 Redis 中按设备隔离的登录会话。
 */
@Repository
@ConditionalOnProperty(prefix = "hmtt.gateway.auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GatewayLoginSessionRepository {

    private static final String KEY_PREFIX = "hmtt:auth:session:";

    private final StringRedisTemplate stringRedisTemplate;

    public GatewayLoginSessionRepository(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 查询会话绑定的用户 ID；会话不存在时返回空。
     */
    public Optional<Long> findUserId(UUID sessionId) {
        Object value = stringRedisTemplate.opsForHash().get(KEY_PREFIX + sessionId, "userId");
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(Long.valueOf(String.valueOf(value)));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("Redis 登录会话数据损坏", exception);
        }
    }
}
