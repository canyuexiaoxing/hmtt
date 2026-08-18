package com.hmtt.user.security;

import com.hmtt.user.exception.AuthException;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RefreshTokenServiceTest {

    private final RefreshTokenService refreshTokenService = new RefreshTokenService();

    @Test
    void shouldCreateParseAndHashRefreshToken() {
        UUID sessionId = UUID.randomUUID();

        String token = refreshTokenService.create(sessionId);
        RefreshTokenParts parts = refreshTokenService.parse(token);

        assertThat(parts.sessionId()).isEqualTo(sessionId);
        assertThat(parts.rawToken()).isEqualTo(token);
        assertThat(refreshTokenService.hash(token)).hasSize(64);
    }

    @Test
    void shouldGenerateDifferentRandomValuesForSameSession() {
        UUID sessionId = UUID.randomUUID();

        String first = refreshTokenService.create(sessionId);
        String second = refreshTokenService.create(sessionId);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void shouldRejectMalformedRefreshToken() {
        assertThatThrownBy(() -> refreshTokenService.parse("not-a-refresh-token"))
                .isInstanceOf(AuthException.class)
                .hasMessage("登录已失效，请重新登录");
    }
}
