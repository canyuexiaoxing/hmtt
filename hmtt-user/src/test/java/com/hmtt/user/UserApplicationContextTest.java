package com.hmtt.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证用户服务测试环境使用独立数据库，并由 Flyway 初始化表结构。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class UserApplicationContextTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldStartWithDedicatedTestDatabaseAndApplyFlywayMigrations() {
        String database = jdbcTemplate.queryForObject("SELECT DATABASE()", String.class);
        Integer initialMigrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history "
                        + "WHERE version IN ('1', '2') AND success = 1",
                Integer.class
        );

        assertThat(database).isEqualTo("hmtt_user_test");
        assertThat(initialMigrationCount).isEqualTo(2);
    }
}
