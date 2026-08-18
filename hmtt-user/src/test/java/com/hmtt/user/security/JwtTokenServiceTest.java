package com.hmtt.user.security;

import com.hmtt.user.config.AuthTokenProperties;
import com.hmtt.user.exception.AuthException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenServiceTest {

    private Path privateKeyFile;

    private JwtTokenService jwtTokenService;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();

        privateKeyFile = Files.createTempFile("hmtt-test-rs256-", ".der");
        Files.write(privateKeyFile, keyPair.getPrivate().getEncoded());

        AuthTokenProperties properties = new AuthTokenProperties();
        properties.getJwt().setPrivateKeyPath(privateKeyFile.toString());
        properties.getJwt().setAccessTokenTtl(Duration.ofMinutes(30));
        jwtTokenService = new JwtTokenService(properties);
    }

    @AfterEach
    void tearDown() throws Exception {
        Files.deleteIfExists(privateKeyFile);
    }

    @Test
    void shouldIssueAndParseRs256AccessToken() {
        UUID sessionId = UUID.randomUUID();

        String token = jwtTokenService.issue(1001L, sessionId);
        AccessTokenClaims claims = jwtTokenService.parse(token);

        assertThat(claims.userId()).isEqualTo(1001L);
        assertThat(claims.sessionId()).isEqualTo(sessionId);
        assertThat(claims.expiresAt()).isAfter(claims.issuedAt());
    }

    @Test
    void shouldRejectTamperedAccessToken() {
        String token = jwtTokenService.issue(1001L, UUID.randomUUID());

        assertThatThrownBy(() -> jwtTokenService.parse(token + "x"))
                .isInstanceOf(AuthException.class)
                .hasMessage("登录已失效，请重新登录");
    }
}
