package com.hmtt.user.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class LoginSessionRepositoryTest {

    @Autowired
    private LoginSessionRepository loginSessionRepository;

    private UUID sessionId;

    @AfterEach
    void cleanUp() {
        if (sessionId != null) {
            loginSessionRepository.delete(sessionId);
        }
    }

    @Test
    void shouldCreateFindRotateAndDeleteSession() {
        sessionId = UUID.randomUUID();
        Instant now = Instant.now();
        LoginSession session = new LoginSession(sessionId, 1001L, "old-hash", now, now.plus(Duration.ofDays(7)));

        loginSessionRepository.create(session);

        Optional<LoginSession> stored = loginSessionRepository.find(sessionId);
        assertThat(stored).contains(session);
        assertThat(loginSessionRepository.rotate(sessionId, "wrong-hash", "new-hash", Duration.ofDays(7))).isFalse();
        assertThat(loginSessionRepository.rotate(sessionId, "old-hash", "new-hash", Duration.ofDays(7))).isTrue();
        assertThat(loginSessionRepository.rotate(sessionId, "old-hash", "another-hash", Duration.ofDays(7))).isFalse();

        loginSessionRepository.delete(sessionId);

        assertThat(loginSessionRepository.find(sessionId)).isEmpty();
    }
}
