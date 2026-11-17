package com.hmtt.media.outbox;

import com.hmtt.media.mapper.MediaOutboxEventMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** 验证关闭自动投递时确实不注册 Outbox 调度任务。 */
class OutboxSchedulingTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfiguration.class)
            .withBean(MediaOutboxEventMapper.class, () -> mock(MediaOutboxEventMapper.class))
            .withBean(RabbitTemplate.class, () -> mock(RabbitTemplate.class));

    @Test
    void shouldNotRegisterTaskWhenDisabled() {
        runner.withPropertyValues("hmtt.media.outbox.scheduling-enabled=false").run(context ->
                assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).isEmpty());
    }

    @Test
    void shouldKeepDevelopmentTaskEnabledByDefault() {
        runner.run(context ->
                assertThat(context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks()).hasSize(1));
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableScheduling
    @ComponentScan(basePackageClasses = OutboxEventPublisher.class,
            excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE,
                    classes = SchedulingConfiguration.class))
    static class SchedulingConfiguration {
    }
}
