package com.hmtt.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class GatewayAuthConfigurationTest {

    @Test
    void shouldCreateLoadBalancedWebClientBuilder() {
        WebClient.Builder builder = new GatewayAuthConfiguration().gatewayWebClientBuilder();

        assertNotNull(builder);
    }
}
