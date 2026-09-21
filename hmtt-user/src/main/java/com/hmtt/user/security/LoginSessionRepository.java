package com.hmtt.user.security;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 管理 Redis 中按设备隔离的登录会话。
 */
@Repository
public class LoginSessionRepository {

    private static final String KEY_PREFIX = "hmtt:auth:session:";
    private static final String USER_SESSIONS_KEY_PREFIX = "hmtt:auth:user-sessions:";
    private static final DefaultRedisScript<Long> ROTATE_REFRESH_TOKEN_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'refreshTokenHash') ~= ARGV[1] then
                return 0
            end
            redis.call('HSET', KEYS[1], 'refreshTokenHash', ARGV[2])
            redis.call('EXPIRE', KEYS[1], ARGV[3])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> DELETE_ALL_USER_SESSIONS_SCRIPT = new DefaultRedisScript<>("""
            local sessionIds = redis.call('SMEMBERS', KEYS[1])
            for _, sessionId in ipairs(sessionIds) do
                redis.call('DEL', ARGV[1] .. sessionId)
            end
            redis.call('DEL', KEYS[1])
            return #sessionIds
            """, Long.class);

    private final StringRedisTemplate stringRedisTemplate;

    public LoginSessionRepository(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    /**
     * 新建一个带绝对过期时间的 Redis 会话。
     */
    public void create(LoginSession session) {
        String key = key(session.sessionId());
        Duration remainingTtl = Duration.between(Instant.now(), session.expiresAt());
        stringRedisTemplate.opsForHash().putAll(key, Map.of(
                "userId", session.userId().toString(),
                "refreshTokenHash", session.refreshTokenHash(),
                "createdAt", session.createdAt().toString(),
                "expiresAt", session.expiresAt().toString()
        ));
        stringRedisTemplate.expire(key, remainingTtl);
        String userSessionsKey = userSessionsKey(session.userId());
        stringRedisTemplate.opsForSet().add(userSessionsKey, session.sessionId().toString());
        stringRedisTemplate.expire(userSessionsKey, remainingTtl);
    }

    /**
     * 按会话 ID 查询会话；Key 不存在时返回空。
     */
    public Optional<LoginSession> find(UUID sessionId) {
        Map<Object, Object> values = stringRedisTemplate.opsForHash().entries(key(sessionId));
        if (values.isEmpty()) {
            return Optional.empty();
        }

        try {
            return Optional.of(new LoginSession(
                    sessionId,
                    Long.valueOf(String.valueOf(values.get("userId"))),
                    String.valueOf(values.get("refreshTokenHash")),
                    Instant.parse(String.valueOf(values.get("createdAt"))),
                    Instant.parse(String.valueOf(values.get("expiresAt")))
            ));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("Redis 登录会话数据损坏", exception);
        }
    }

    /**
     * 仅当旧摘要匹配时原子替换为新摘要，避免并发刷新产生两个有效 Refresh Token。
     */
    public boolean rotate(UUID sessionId, String oldHash, String newHash, Duration remainingTtl) {
        Long result = stringRedisTemplate.execute(
                ROTATE_REFRESH_TOKEN_SCRIPT,
                List.of(key(sessionId)),
                oldHash,
                newHash,
                String.valueOf(Math.max(1, remainingTtl.toSeconds()))
        );
        return Long.valueOf(1).equals(result);
    }

    /**
     * 删除当前设备的会话，使其不能再刷新 Token。
     */
    public void delete(UUID sessionId) {
        find(sessionId).ifPresent(session -> {
            stringRedisTemplate.delete(key(sessionId));
            stringRedisTemplate.opsForSet().remove(
                    userSessionsKey(session.userId()),
                    sessionId.toString()
            );
        });
    }

    /**
     * 删除用户在所有设备上的登录会话；重复删除或会话自然过期时仍可安全执行。
     */
    public void deleteAllByUserId(Long userId) {
        stringRedisTemplate.execute(
                DELETE_ALL_USER_SESSIONS_SCRIPT,
                List.of(userSessionsKey(userId)),
                KEY_PREFIX
        );
    }

    private String key(UUID sessionId) {
        return KEY_PREFIX + sessionId;
    }

    private String userSessionsKey(Long userId) {
        return USER_SESSIONS_KEY_PREFIX + userId;
    }
}
