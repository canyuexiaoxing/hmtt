package com.hmtt.user.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class AuthTokenPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class);

    @Test
    void shouldBindAuthenticationTokenProperties() {
        contextRunner
                .withPropertyValues(
                        "hmtt.auth.jwt.private-key-path=build/test-private.der",
                        "hmtt.auth.jwt.access-token-ttl=PT30M",
                        "hmtt.auth.refresh-token-ttl=P7D",
                        "hmtt.auth.cookie.name=hmtt_refresh_token",
                        "hmtt.auth.cookie.secure=false",
                        "hmtt.auth.cookie.same-site=Lax"
                )
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AuthTokenProperties properties = context.getBean(AuthTokenProperties.class);

                    assertThat(properties.getJwt().getPrivateKeyPath()).isEqualTo("build/test-private.der");
                    assertThat(properties.getJwt().getAccessTokenTtl()).isEqualTo(Duration.ofMinutes(30));
                    assertThat(properties.getRefreshTokenTtl()).isEqualTo(Duration.ofDays(7));
                    assertThat(properties.getCookie().getName()).isEqualTo("hmtt_refresh_token");
                    assertThat(properties.getCookie().isSecure()).isFalse();
                    assertThat(properties.getCookie().getSameSite()).isEqualTo("Lax");
                });
    }

    @Test
    void shouldRejectMissingPrivateKeyPath() {
        contextRunner
                .withPropertyValues("hmtt.auth.jwt.private-key-path=")
                .run(context -> assertThat(context).hasFailed());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(AuthTokenProperties.class)
    static class TestConfiguration {
    }
}
