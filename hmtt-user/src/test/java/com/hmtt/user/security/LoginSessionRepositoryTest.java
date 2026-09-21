package com.hmtt.user.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis 登录会话仓储单元测试。
 */
@ExtendWith(MockitoExtension.class)
class LoginSessionRepositoryTest {

    private static final long USER_ID = 1001L;

    @Mock
    private StringRedisTemplate stringRedisTemplate;

    @Mock
    private HashOperations<String, Object, Object> hashOperations;

    @Mock
    private SetOperations<String, String> setOperations;

    @Test
    void shouldIndexSessionByUserWhenCreatingSession() {
        UUID sessionId = UUID.randomUUID();
        LoginSession session = new LoginSession(
                sessionId,
                USER_ID,
                "refresh-token-hash",
                Instant.now(),
                Instant.now().plus(Duration.ofDays(7))
        );
        when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
        when(stringRedisTemplate.opsForSet()).thenReturn(setOperations);
        LoginSessionRepository repository = new LoginSessionRepository(stringRedisTemplate);

        repository.create(session);

        String userSessionsKey = "hmtt:auth:user-sessions:" + USER_ID;
        verify(setOperations).add(userSessionsKey, sessionId.toString());
        verify(stringRedisTemplate).expire(eq(userSessionsKey), any(Duration.class));
    }

    @Test
    void shouldRemoveSessionFromUserIndexWhenDeletingCurrentDeviceSession() {
        UUID sessionId = UUID.randomUUID();
        String sessionKey = "hmtt:auth:session:" + sessionId;
        when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
        when(hashOperations.entries(sessionKey)).thenReturn(Map.of(
                "userId", String.valueOf(USER_ID),
                "refreshTokenHash", "refresh-token-hash",
                "createdAt", Instant.now().toString(),
                "expiresAt", Instant.now().plus(Duration.ofDays(7)).toString()
        ));
        when(stringRedisTemplate.opsForSet()).thenReturn(setOperations);
        LoginSessionRepository repository = new LoginSessionRepository(stringRedisTemplate);

        repository.delete(sessionId);

        verify(stringRedisTemplate).delete(sessionKey);
        verify(setOperations).remove("hmtt:auth:user-sessions:" + USER_ID, sessionId.toString());
    }
}
