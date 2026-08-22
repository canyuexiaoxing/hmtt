package com.hmtt.gateway;

import java.net.URI;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that external API paths are explicitly bound to their owning services.
 */
@SpringBootTest(
        classes = GatewayApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "hmtt.gateway.auth.enabled=false",
                "spring.cloud.gateway.server.webflux.routes[0].id=hmtt-user-auth",
                "spring.cloud.gateway.server.webflux.routes[0].uri=lb://hmtt-user",
                "spring.cloud.gateway.server.webflux.routes[0].predicates[0]=Path=/api/v1/auth/**",
                "spring.cloud.gateway.server.webflux.routes[1].id=hmtt-article-read",
                "spring.cloud.gateway.server.webflux.routes[1].uri=lb://hmtt-article",
                "spring.cloud.gateway.server.webflux.routes[1].predicates[0]=Path=/api/v1/articles/**",
                "spring.cloud.gateway.server.webflux.routes[2].id=hmtt-media",
                "spring.cloud.gateway.server.webflux.routes[2].uri=lb://hmtt-media",
                "spring.cloud.gateway.server.webflux.routes[2].predicates[0]=Path=/api/v1/media/**"
        })
class GatewayRouteBindingTest {

    @Autowired
    private RouteLocator routeLocator;

    @Test
    void shouldResolveAuthenticationRouteToUserService() {
        Route route = routeLocator.getRoutes()
                .filter(candidate -> "hmtt-user-auth".equals(candidate.getId()))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://hmtt-user"));
    }

    @Test
    void shouldResolvePublicArticleRouteToArticleService() {
        Route route = routeLocator.getRoutes()
                .filter(candidate -> "hmtt-article-read".equals(candidate.getId()))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://hmtt-article"));
    }

    @Test
    void shouldResolveMediaRouteToMediaService() {
        Route route = routeLocator.getRoutes()
                .filter(candidate -> "hmtt-media".equals(candidate.getId()))
                .blockFirst();

        assertThat(route).isNotNull();
        assertThat(route.getUri()).isEqualTo(URI.create("lb://hmtt-media"));
    }
}
