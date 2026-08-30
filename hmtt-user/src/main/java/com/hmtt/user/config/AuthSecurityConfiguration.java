package com.hmtt.user.config;

import com.hmtt.user.security.JwtTokenService;
import com.hmtt.user.security.RefreshTokenService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 注册用户认证所需的 Token 安全组件。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({AuthTokenProperties.class, SmsVerificationProperties.class})
public class AuthSecurityConfiguration {

    @Bean
    public JwtTokenService jwtTokenService(AuthTokenProperties properties) {
        return new JwtTokenService(properties);
    }

    @Bean
    public RefreshTokenService refreshTokenService() {
        return new RefreshTokenService();
    }
}
