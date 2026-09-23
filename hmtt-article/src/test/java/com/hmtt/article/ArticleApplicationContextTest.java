package com.hmtt.article;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证文章服务可在不依赖 Nacos 的本地环境完成启动和数据库迁移。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ArticleApplicationContextTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldUseDedicatedDatabaseAndApplyAllFlywayMigrations() {
        String database = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
        Integer migrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version IN ('1', '2') AND success = 1",
                Integer.class
        );
        Integer readCountColumn = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM information_schema.columns
                WHERE table_schema = DATABASE() AND table_name = 'article_info'
                  AND column_name = 'read_count'
                """, Integer.class);
        Integer enabledChannelCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM article_channel WHERE enabled = 1",
                Integer.class
        );

        assertThat(database).isEqualTo("hmtt_article_test");
        assertThat(migrationCount).isEqualTo(2);
        assertThat(readCountColumn).isEqualTo(1);
        assertThat(enabledChannelCount).isEqualTo(5);
    }
}
