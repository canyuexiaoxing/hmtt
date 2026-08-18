package com.hmtt.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayAuthPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfiguration.class)
            .withPropertyValues(
                    "hmtt.gateway.auth.enabled=true",
                    "hmtt.gateway.auth.public-key-path=build/test-public.der",
                    "hmtt.gateway.auth.public-endpoints[0].method=POST",
                    "hmtt.gateway.auth.public-endpoints[0].path=/api/v1/auth/login",
                    "hmtt.gateway.auth.public-endpoints[1].method=POST",
                    "hmtt.gateway.auth.public-endpoints[1].path=/api/v1/auth/refresh"
            );

    @Test
    void shouldBindGatewayAuthenticationProperties() {
        contextRunner.run(context -> {
            GatewayAuthProperties properties = context.getBean(GatewayAuthProperties.class);

            assertThat(properties.isEnabled()).isTrue();
            assertThat(properties.getPublicKeyPath()).isEqualTo("build/test-public.der");
            assertThat(properties.getPublicEndpoints())
                    .extracting(GatewayAuthProperties.PublicEndpoint::getMethod,
                            GatewayAuthProperties.PublicEndpoint::getPath)
                    .containsExactly(
                            org.assertj.core.groups.Tuple.tuple("POST", "/api/v1/auth/login"),
                            org.assertj.core.groups.Tuple.tuple("POST", "/api/v1/auth/refresh")
                    );
        });
    }

    @EnableConfigurationProperties(GatewayAuthProperties.class)
    static class TestConfiguration {
    }
}
