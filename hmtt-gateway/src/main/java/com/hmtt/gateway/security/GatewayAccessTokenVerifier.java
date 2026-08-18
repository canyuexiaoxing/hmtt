package com.hmtt.gateway.security;

import com.hmtt.gateway.config.GatewayAuthProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.UUID;

/**
 * 使用 RSA 公钥验证用户服务签发的 RS256 Access Token。
 */
@Component
@ConditionalOnProperty(prefix = "hmtt.gateway.auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GatewayAccessTokenVerifier {

    private final RSAPublicKey publicKey;

    public GatewayAccessTokenVerifier(GatewayAuthProperties properties) {
        this.publicKey = loadPublicKey(properties.getPublicKeyPath());
    }

    /**
     * 验证签名和过期时间，并提取网关需要的用户与会话标识。
     */
    public AuthenticatedPrincipal verify(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(publicKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            String subject = claims.getSubject();
            String tokenId = claims.getId();
            if (!StringUtils.hasText(subject) || !StringUtils.hasText(tokenId)) {
                throw new InvalidAccessTokenException();
            }

            long userId = Long.parseLong(subject);
            if (userId <= 0) {
                throw new InvalidAccessTokenException();
            }
            return new AuthenticatedPrincipal(userId, UUID.fromString(tokenId));
        } catch (InvalidAccessTokenException exception) {
            throw exception;
        } catch (JwtException | IllegalArgumentException exception) {
            throw new InvalidAccessTokenException(exception);
        }
    }

    private RSAPublicKey loadPublicKey(String publicKeyPath) {
        if (!StringUtils.hasText(publicKeyPath)) {
            throw new IllegalStateException("未配置 JWT 公钥文件路径");
        }
        try {
            byte[] encoded = Files.readAllBytes(Path.of(publicKeyPath));
            PublicKey key = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(encoded));
            return (RSAPublicKey) key;
        } catch (IOException | java.security.GeneralSecurityException | ClassCastException exception) {
            throw new IllegalStateException("无法加载 JWT 公钥文件", exception);
        }
    }
}
