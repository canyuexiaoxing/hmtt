package com.hmtt.article.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class ArticleCachePropertiesTest {

    @Test
    void shouldBindCacheAndReadCountSettings() {
        new ApplicationContextRunner()
                .withUserConfiguration(ArticleCacheConfiguration.class)
                .withPropertyValues(
                        "hmtt.article.cache.detail-ttl=30m",
                        "hmtt.article.cache.detail-ttl-jitter=5m",
                        "hmtt.article.cache.empty-ttl=2m",
                        "hmtt.article.cache.rebuild-lock-ttl=10s",
                        "hmtt.article.read-count.counter-ttl=7d",
                        "hmtt.article.read-count.sync-delay=30s",
                        "hmtt.article.read-count.sync-batch-size=200"
                )
                .run(context -> {
                    ArticleCacheProperties properties = context.getBean(ArticleCacheProperties.class);
                    assertThat(properties.getCache().getDetailTtl()).isEqualTo(Duration.ofMinutes(30));
                    assertThat(properties.getCache().getDetailTtlJitter()).isEqualTo(Duration.ofMinutes(5));
                    assertThat(properties.getCache().getEmptyTtl()).isEqualTo(Duration.ofMinutes(2));
                    assertThat(properties.getCache().getRebuildLockTtl()).isEqualTo(Duration.ofSeconds(10));
                    assertThat(properties.getReadCount().getCounterTtl()).isEqualTo(Duration.ofDays(7));
                    assertThat(properties.getReadCount().getSyncDelay()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(properties.getReadCount().getSyncBatchSize()).isEqualTo(200);
                });
    }
}
