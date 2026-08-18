package com.hmtt.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.gateway.config.GatewayAuthProperties;
import com.hmtt.gateway.security.AuthenticatedPrincipal;
import com.hmtt.gateway.security.GatewayAccessTokenVerifier;
import com.hmtt.gateway.security.GatewayLoginSessionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static reactor.core.publisher.Mono.empty;

class GatewayAuthenticationFilterTest {

    @Test
    void shouldAllowPublicLoginWithoutAccessToken() {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(org.mockito.ArgumentMatchers.any())).thenReturn(empty());
        GatewayAuthenticationFilter filter = filter();

        filter.filter(exchange(HttpMethod.POST, "/api/v1/auth/login", null), chain).block();

        org.mockito.Mockito.verify(chain).filter(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldAllowPublicArticleReadWithPathPatternWithoutAccessToken() {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        when(chain.filter(org.mockito.ArgumentMatchers.any())).thenReturn(empty());
        GatewayAuthenticationFilter filter = filter();

        filter.filter(exchange(HttpMethod.GET, "/api/v1/articles/1001", null), chain).block();

        org.mockito.Mockito.verify(chain).filter(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldRejectArticleWriteWithoutAccessTokenEvenWhenReadPathIsPublic() {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        GatewayAuthenticationFilter filter = filter();
        MockServerWebExchange exchange = exchange(HttpMethod.POST, "/api/v1/articles/1001", null);

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        org.mockito.Mockito.verifyNoInteractions(chain);
    }

    @Test
    void shouldRejectProtectedRequestWithoutAccessToken() {
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        GatewayAuthenticationFilter filter = filter();
        MockServerWebExchange exchange = exchange(HttpMethod.POST, "/api/v1/auth/logout", null);

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        org.mockito.Mockito.verifyNoInteractions(chain);
    }

    @Test
    void shouldForwardTrustedIdentityHeadersForValidSession() {
        GatewayAccessTokenVerifier verifier = mock(GatewayAccessTokenVerifier.class);
        GatewayLoginSessionRepository repository = mock(GatewayLoginSessionRepository.class);
        UUID sessionId = UUID.randomUUID();
        when(verifier.verify("access-token")).thenReturn(new AuthenticatedPrincipal(1001L, sessionId));
        when(repository.findUserId(sessionId)).thenReturn(Optional.of(1001L));
        GatewayAuthenticationFilter filter = filter(verifier, repository);
        AtomicReference<ServerHttpRequest> forwardedRequest = new AtomicReference<>();
        GatewayFilterChain chain = exchange -> {
            forwardedRequest.set(exchange.getRequest());
            return empty();
        };

        filter.filter(exchange(HttpMethod.POST, "/api/v1/auth/logout", "Bearer access-token",
                "forged-user", "forged-session"), chain).block();

        assertThat(forwardedRequest.get().getHeaders().getFirst("X-User-Id")).isEqualTo("1001");
        assertThat(forwardedRequest.get().getHeaders().getFirst("X-Session-Id")).isEqualTo(sessionId.toString());
    }

    @Test
    void shouldReturnServiceUnavailableWhenRedisCannotBeRead() {
        GatewayAccessTokenVerifier verifier = mock(GatewayAccessTokenVerifier.class);
        GatewayLoginSessionRepository repository = mock(GatewayLoginSessionRepository.class);
        UUID sessionId = UUID.randomUUID();
        when(verifier.verify("access-token")).thenReturn(new AuthenticatedPrincipal(1001L, sessionId));
        when(repository.findUserId(sessionId)).thenThrow(new DataAccessResourceFailureException("Redis unavailable"));
        GatewayFilterChain chain = mock(GatewayFilterChain.class);
        MockServerWebExchange exchange = exchange(HttpMethod.POST, "/api/v1/auth/logout", "Bearer access-token");

        filter(verifier, repository).filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        org.mockito.Mockito.verifyNoInteractions(chain);
    }

    private GatewayAuthenticationFilter filter() {
        return filter(mock(GatewayAccessTokenVerifier.class), mock(GatewayLoginSessionRepository.class));
    }

    private GatewayAuthenticationFilter filter(GatewayAccessTokenVerifier verifier,
                                               GatewayLoginSessionRepository repository) {
        return new GatewayAuthenticationFilter(properties(), verifier, repository, new ObjectMapper());
    }

    private GatewayAuthProperties properties() {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        GatewayAuthProperties.PublicEndpoint login = new GatewayAuthProperties.PublicEndpoint();
        login.setMethod("POST");
        login.setPath("/api/v1/auth/login");
        GatewayAuthProperties.PublicEndpoint refresh = new GatewayAuthProperties.PublicEndpoint();
        refresh.setMethod("POST");
        refresh.setPath("/api/v1/auth/refresh");
        GatewayAuthProperties.PublicEndpoint articleRead = new GatewayAuthProperties.PublicEndpoint();
        articleRead.setMethod("GET");
        articleRead.setPath("/api/v1/articles/**");
        properties.setPublicEndpoints(List.of(login, refresh, articleRead));
        return properties;
    }

    private MockServerWebExchange exchange(HttpMethod method, String path, String authorization) {
        return exchange(method, path, authorization, null, null);
    }

    private MockServerWebExchange exchange(HttpMethod method, String path, String authorization,
                                           String userId, String sessionId) {
        MockServerHttpRequest.BaseBuilder<?> request = MockServerHttpRequest.method(method, path);
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }
        if (userId != null) {
            request.header("X-User-Id", userId);
        }
        if (sessionId != null) {
            request.header("X-Session-Id", sessionId);
        }
        return MockServerWebExchange.from(request);
    }
}
