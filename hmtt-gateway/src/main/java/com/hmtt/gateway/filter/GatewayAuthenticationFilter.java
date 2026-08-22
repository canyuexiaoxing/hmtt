package com.hmtt.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hmtt.common.web.Result;
import com.hmtt.gateway.config.GatewayAuthProperties;
import com.hmtt.gateway.security.AuthenticatedPrincipal;
import com.hmtt.gateway.security.GatewayAccessTokenVerifier;
import com.hmtt.gateway.security.GatewayLoginSessionRepository;
import com.hmtt.gateway.security.GatewayUserRole;
import com.hmtt.gateway.security.GatewayUserRoleClient;
import com.hmtt.gateway.security.InvalidAccessTokenException;
import com.hmtt.gateway.security.UserRoleNotFoundException;
import com.hmtt.gateway.security.UserRoleUnavailableException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Optional;

/**
 * 在网关转发前验证 Access Token 和 Redis 登录会话。
 */
@Component
@ConditionalOnProperty(prefix = "hmtt.gateway.auth", name = "enabled", havingValue = "true", matchIfMissing = true)
public class GatewayAuthenticationFilter implements GlobalFilter, Ordered {

    private static final String USER_ID_HEADER = "X-User-Id";
    private static final String SESSION_ID_HEADER = "X-Session-Id";
    private static final String USER_ROLE_HEADER = "X-User-Role";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    private final GatewayAuthProperties properties;
    private final GatewayAccessTokenVerifier accessTokenVerifier;
    private final GatewayLoginSessionRepository loginSessionRepository;
    private final GatewayUserRoleClient userRoleClient;
    private final ObjectMapper objectMapper;

    public GatewayAuthenticationFilter(GatewayAuthProperties properties,
                                       GatewayAccessTokenVerifier accessTokenVerifier,
                                       GatewayLoginSessionRepository loginSessionRepository,
                                       GatewayUserRoleClient userRoleClient,
                                       ObjectMapper objectMapper) {
        this.properties = properties;
        this.accessTokenVerifier = accessTokenVerifier;
        this.loginSessionRepository = loginSessionRepository;
        this.userRoleClient = userRoleClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        if (request.getMethod() == HttpMethod.OPTIONS || isPublicEndpoint(request)) {
            return chain.filter(exchange);
        }

        try {
            AuthenticatedPrincipal principal = accessTokenVerifier.verify(extractBearerToken(request));
            Optional<Long> sessionUserId = loginSessionRepository.findUserId(principal.sessionId());
            if (sessionUserId.isEmpty() || !sessionUserId.get().equals(principal.userId())) {
                return writeError(exchange, HttpStatus.UNAUTHORIZED, "Access Token 无效或已过期");
            }
            return userRoleClient.findRole(principal.userId())
                    .flatMap(role -> chain.filter(exchange.mutate().request(trustedRequest(request, principal, role)).build()))
                    .onErrorResume(UserRoleNotFoundException.class,
                            exception -> writeError(exchange, HttpStatus.UNAUTHORIZED, "用户不存在或不可用"))
                    .onErrorResume(UserRoleUnavailableException.class,
                            exception -> writeError(exchange, HttpStatus.SERVICE_UNAVAILABLE, "认证服务暂不可用"));
        } catch (InvalidAccessTokenException exception) {
            return writeError(exchange, HttpStatus.UNAUTHORIZED, "Access Token 无效或已过期");
        } catch (DataAccessException | IllegalStateException exception) {
            return writeError(exchange, HttpStatus.SERVICE_UNAVAILABLE, "认证服务暂不可用");
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    private boolean isPublicEndpoint(ServerHttpRequest request) {
        return properties.getPublicEndpoints().stream().anyMatch(endpoint ->
                request.getMethod() != null
                        && request.getMethod().name().equalsIgnoreCase(endpoint.getMethod())
                        && PATH_MATCHER.match(endpoint.getPath(), request.getPath().pathWithinApplication().value())
        );
    }

    private String extractBearerToken(ServerHttpRequest request) {
        List<String> authorizations = request.getHeaders().getOrEmpty(HttpHeaders.AUTHORIZATION);
        if (authorizations.size() != 1 || !authorizations.get(0).startsWith(BEARER_PREFIX)) {
            throw new InvalidAccessTokenException();
        }
        String token = authorizations.get(0).substring(BEARER_PREFIX.length()).trim();
        if (!StringUtils.hasText(token)) {
            throw new InvalidAccessTokenException();
        }
        return token;
    }

    private ServerHttpRequest trustedRequest(ServerHttpRequest request,
                                             AuthenticatedPrincipal principal,
                                             GatewayUserRole role) {
        return request.mutate().headers(headers -> {
            headers.remove(USER_ID_HEADER);
            headers.remove(SESSION_ID_HEADER);
            headers.remove(USER_ROLE_HEADER);
            headers.set(USER_ID_HEADER, principal.userId().toString());
            headers.set(SESSION_ID_HEADER, principal.sessionId().toString());
            headers.set(USER_ROLE_HEADER, role.name());
        }).build();
    }

    private Mono<Void> writeError(ServerWebExchange exchange, HttpStatus status, String message) {
        byte[] body;
        try {
            body = objectMapper.writeValueAsBytes(Result.failure(status.value(), message));
        } catch (JsonProcessingException exception) {
            return Mono.error(exception);
        }
        exchange.getResponse().setStatusCode(status);
        exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
        DataBuffer buffer = exchange.getResponse().bufferFactory().wrap(body);
        return exchange.getResponse().writeWith(Mono.just(buffer));
    }
}
