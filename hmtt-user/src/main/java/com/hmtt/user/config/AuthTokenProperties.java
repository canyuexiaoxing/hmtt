package com.hmtt.user.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * 用户认证 Token 的非敏感配置。
 *
 * <p>私钥本身不属于配置内容，只通过 {@code privateKeyPath} 指向由环境变量提供的本地文件。</p>
 */
@Validated
@ConfigurationProperties(prefix = "hmtt.auth")
public class AuthTokenProperties {

    @Valid
    private Jwt jwt = new Jwt();

    @NotNull
    private Duration refreshTokenTtl = Duration.ofDays(7);

    @Valid
    private Cookie cookie = new Cookie();

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Duration getRefreshTokenTtl() {
        return refreshTokenTtl;
    }

    public void setRefreshTokenTtl(Duration refreshTokenTtl) {
        this.refreshTokenTtl = refreshTokenTtl;
    }

    public Cookie getCookie() {
        return cookie;
    }

    public void setCookie(Cookie cookie) {
        this.cookie = cookie;
    }

    public static class Jwt {

        @NotBlank
        private String privateKeyPath;

        @NotNull
        private Duration accessTokenTtl = Duration.ofMinutes(30);

        public String getPrivateKeyPath() {
            return privateKeyPath;
        }

        public void setPrivateKeyPath(String privateKeyPath) {
            this.privateKeyPath = privateKeyPath;
        }

        public Duration getAccessTokenTtl() {
            return accessTokenTtl;
        }

        public void setAccessTokenTtl(Duration accessTokenTtl) {
            this.accessTokenTtl = accessTokenTtl;
        }
    }

    public static class Cookie {

        @NotBlank
        private String name = "hmtt_refresh_token";

        private boolean secure;

        @NotBlank
        private String sameSite = "Lax";

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public boolean isSecure() {
            return secure;
        }

        public void setSecure(boolean secure) {
            this.secure = secure;
        }

        public String getSameSite() {
            return sameSite;
        }

        public void setSameSite(String sameSite) {
            this.sameSite = sameSite;
        }
    }
}
