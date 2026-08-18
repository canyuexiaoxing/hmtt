package com.hmtt.article;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证文章服务可在不依赖 Nacos 的本地环境完成启动和数据库迁移。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = {
                "spring.cloud.nacos.config.enabled=false",
                "spring.cloud.nacos.discovery.enabled=false",
                "spring.datasource.url=jdbc:mysql://localhost:3306/hmtt_article?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true",
                "spring.datasource.username=hmtt",
                "spring.datasource.password=hmtt123456",
                "spring.rabbitmq.host=localhost",
                "spring.rabbitmq.port=5672",
                "spring.rabbitmq.username=hmtt",
                "spring.rabbitmq.password=hmtt123456"
        }
)
class ArticleApplicationContextTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldStartApplyInitialFlywayMigrationAndSeedChannels() {
        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                Integer.class
        );
        Integer enabledChannelCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM article_channel WHERE enabled = 1",
                Integer.class
        );

        assertThat(migrationCount).isEqualTo(1);
        assertThat(enabledChannelCount).isEqualTo(5);
    }
}
