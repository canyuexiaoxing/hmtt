package com.hmtt.user.security;

import com.hmtt.user.config.AuthTokenProperties;
import com.hmtt.user.exception.AuthException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * 使用 RS256 签发和验证短期 Access Token。
 */
public class JwtTokenService {

    private static final String INVALID_SESSION_MESSAGE = "登录已失效，请重新登录";

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final AuthTokenProperties properties;

    public JwtTokenService(AuthTokenProperties properties) {
        this.properties = properties;
        this.privateKey = loadPrivateKey(properties.getJwt().getPrivateKeyPath());
        this.publicKey = derivePublicKey(privateKey);
    }

    /**
     * 签发仅包含用户 ID 和会话 ID 的 Access Token。iat  签发时间  exp  过期时间
     */
    public String issue(Long userId, UUID sessionId) {
        Instant issuedAt = Instant.now();
        Instant expiresAt = issuedAt.plus(properties.getJwt().getAccessTokenTtl());

        return Jwts.builder()
                .subject(userId.toString())
                .id(sessionId.toString())
                .issuedAt(Date.from(issuedAt))
                .expiration(Date.from(expiresAt))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    /**
     * 验证签名和有效期，并提取登录所需的声明。
     */
    public AccessTokenClaims parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            return new AccessTokenClaims(
                    Long.parseLong(claims.getSubject()),
                    UUID.fromString(claims.getId()),
                    claims.getIssuedAt().toInstant(),
                    claims.getExpiration().toInstant()
            );
        } catch (JwtException | IllegalArgumentException | NullPointerException exception) {
            throw new AuthException(INVALID_SESSION_MESSAGE);
        }
    }

    private RSAPrivateKey loadPrivateKey(String privateKeyPath) {
        try {
            byte[] encoded = Files.readAllBytes(Path.of(privateKeyPath));
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(encoded));
            return (RSAPrivateKey) key;
        } catch (IOException | java.security.GeneralSecurityException | ClassCastException exception) {
            throw new IllegalStateException("无法加载 JWT 私钥文件", exception);
        }
    }

    private RSAPublicKey derivePublicKey(RSAPrivateKey key) {
        if (!(key instanceof RSAPrivateCrtKey crtKey)) {
            throw new IllegalStateException("JWT 私钥必须包含 RSA 公钥参数");
        }
        try {
            return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(
                    new RSAPublicKeySpec(crtKey.getModulus(), crtKey.getPublicExponent())
            );
        } catch (java.security.GeneralSecurityException exception) {
            throw new IllegalStateException("无法从 JWT 私钥推导公钥", exception);
        }
    }
}
