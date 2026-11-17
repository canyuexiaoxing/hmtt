package com.hmtt.media.outbox;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** 在访问外部基础设施前，阻止测试配置回退到开发环境。 */
class OutboxTestEnvironmentTest {

    /** 测试消息必须进入独立 vhost，而不是开发业务交换机所在的默认 vhost。 */
    @Test
    void shouldSeparateRabbitMessagesFromDevelopment() {
        assertThat(testProperties().getProperty("spring.rabbitmq.virtual-host")).isEqualTo("hmtt_test");
    }

    /** 普通测试只能显式调用投递器，不能由后台任务扫描整个测试库。 */
    @Test
    void shouldDisableAutomaticOutboxPublication() {
        assertThat(testProperties().getProperty("hmtt.media.outbox.scheduling-enabled")).isEqualTo("false");
    }

    private Properties testProperties() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yml"));
        return factory.getObject();
    }
}
