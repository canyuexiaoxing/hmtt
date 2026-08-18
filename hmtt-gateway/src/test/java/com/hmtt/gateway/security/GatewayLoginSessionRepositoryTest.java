package com.hmtt.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GatewayLoginSessionRepositoryTest {

    @SuppressWarnings("unchecked")
    private final HashOperations<String, Object, Object> hashOperations = mock(HashOperations.class);
    private final StringRedisTemplate stringRedisTemplate = mock(StringRedisTemplate.class);
    private final GatewayLoginSessionRepository repository = new GatewayLoginSessionRepository(stringRedisTemplate);

    GatewayLoginSessionRepositoryTest() {
        when(stringRedisTemplate.opsForHash()).thenReturn(hashOperations);
    }

    @Test
    void shouldReturnUserIdForExistingSession() {
        UUID sessionId = UUID.randomUUID();
        when(hashOperations.get("hmtt:auth:session:" + sessionId, "userId")).thenReturn("1001");

        assertThat(repository.findUserId(sessionId)).contains(1001L);
    }

    @Test
    void shouldReturnEmptyWhenSessionDoesNotExist() {
        assertThat(repository.findUserId(UUID.randomUUID())).isEmpty();
    }

    @Test
    void shouldRejectCorruptedUserId() {
        UUID sessionId = UUID.randomUUID();
        when(hashOperations.get("hmtt:auth:session:" + sessionId, "userId")).thenReturn("invalid");

        assertThatThrownBy(() -> repository.findUserId(sessionId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Redis 登录会话数据损坏");
    }
}
