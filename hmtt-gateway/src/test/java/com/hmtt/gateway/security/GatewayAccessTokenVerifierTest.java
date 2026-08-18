package com.hmtt.gateway.security;

import com.hmtt.gateway.config.GatewayAuthProperties;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayAccessTokenVerifierTest {

    @TempDir
    Path temporaryDirectory;

    private KeyPair keyPair;
    private GatewayAccessTokenVerifier verifier;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator keyPairGenerator = KeyPairGenerator.getInstance("RSA");
        keyPairGenerator.initialize(2048);
        keyPair = keyPairGenerator.generateKeyPair();

        Path publicKey = temporaryDirectory.resolve("public.der");
        Files.write(publicKey, keyPair.getPublic().getEncoded());

        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setPublicKeyPath(publicKey.toString());
        verifier = new GatewayAccessTokenVerifier(properties);
    }

    @Test
    void shouldVerifyValidAccessToken() {
        UUID sessionId = UUID.randomUUID();
        String token = createToken("1001", sessionId.toString(), Instant.now().plusSeconds(60));

        assertThat(verifier.verify(token)).isEqualTo(new AuthenticatedPrincipal(1001L, sessionId));
    }

    @Test
    void shouldRejectExpiredAccessToken() {
        String token = createToken("1001", UUID.randomUUID().toString(), Instant.now().minusSeconds(1));

        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(InvalidAccessTokenException.class);
    }

    @Test
    void shouldRejectAccessTokenWithoutSessionId() {
        String token = Jwts.builder()
                .subject("1001")
                .expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();

        assertThatThrownBy(() -> verifier.verify(token))
                .isInstanceOf(InvalidAccessTokenException.class);
    }

    private String createToken(String userId, String sessionId, Instant expiration) {
        return Jwts.builder()
                .subject(userId)
                .id(sessionId)
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(expiration))
                .signWith(keyPair.getPrivate(), Jwts.SIG.RS256)
                .compact();
    }
}
