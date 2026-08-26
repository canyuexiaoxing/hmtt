package com.hmtt.gateway.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * 注册网关鉴权相关配置。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GatewayAuthProperties.class)
public class GatewayAuthConfiguration {

    /**
     * 为内部 HTTP 调用启用 Nacos 服务发现和负载均衡。
     */
    @Bean
    @LoadBalanced
    public WebClient.Builder gatewayWebClientBuilder() {
        return WebClient.builder();
    }
}
