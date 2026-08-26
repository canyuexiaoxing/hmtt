package com.hmtt.gateway.security;

import org.springframework.http.HttpStatusCode;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * 通过服务发现调用用户服务，查询登录用户当前的角色。
 */
@Component
public class GatewayUserRoleClient {

    private final WebClient webClient;

    public GatewayUserRoleClient(@LoadBalanced WebClient.Builder webClientBuilder) {
        this.webClient = webClientBuilder.build();
    }

    /**
     * 查询用户当前角色，并校验内部接口返回的数据完整性。
     *
     * @param userId 已通过 JWT 与 Redis 会话校验的用户 ID
     * @return 当前用户角色
     */
    public Mono<GatewayUserRole> findRole(Long userId) {
        return webClient.get()
                .uri("http://hmtt-user/internal/users/{userId}/role", userId)
                .retrieve()
                .onStatus(status -> status.value() == 404,
                        response -> Mono.error(new UserRoleNotFoundException()))
                .onStatus(HttpStatusCode::isError,
                        response -> Mono.error(new UserRoleUnavailableException("用户角色服务暂不可用")))
                .bodyToMono(UserRoleResponse.class)
                .switchIfEmpty(Mono.error(new UserRoleUnavailableException("用户角色服务返回为空")))
                .map(response -> toRole(userId, response))
                .onErrorMap(exception -> !(exception instanceof UserRoleNotFoundException)
                                && !(exception instanceof UserRoleUnavailableException),
                        exception -> new UserRoleUnavailableException("用户角色服务调用失败", exception));
    }

    private GatewayUserRole toRole(Long userId, UserRoleResponse response) {
        if (response.code() != 0 || response.data() == null || !userId.equals(response.data().userId())) {
            throw new UserRoleUnavailableException("用户角色服务返回非法数据");
        }
        try {
            return GatewayUserRole.valueOf(response.data().role());
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new UserRoleUnavailableException("用户角色服务返回了未知角色", exception);
        }
    }

    private record UserRoleResponse(int code, UserRoleData data) {
    }

    private record UserRoleData(Long userId, String role) {
    }
}
