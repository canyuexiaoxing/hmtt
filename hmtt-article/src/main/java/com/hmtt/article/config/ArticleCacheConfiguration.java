package com.hmtt.article.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/** 注册文章缓存和阅读量配置。 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ArticleCacheProperties.class)
public class ArticleCacheConfiguration {
}
