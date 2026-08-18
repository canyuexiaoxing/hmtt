package com.hmtt.media.outbox;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 声明公开文章事件的 RabbitMQ 拓扑和投递器配置。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OutboxPublisherProperties.class)
public class OutboxMessagingConfiguration {

    public static final String ARTICLE_EVENT_EXCHANGE = "hmtt.article.events";
    public static final String ARTICLE_PUBLISHED_ROUTING_KEY = "article.published";
    public static final String ARTICLE_PUBLISHED_QUEUE = "hmtt.article.published";

    /** 声明公开文章事件使用的持久化主题交换机。 */
    @Bean
    public TopicExchange articleEventExchange() {
        return new TopicExchange(ARTICLE_EVENT_EXCHANGE, true, false);
    }

    /** 声明公开文章事件消费者使用的持久化队列。 */
    @Bean
    public Queue articlePublishedQueue() {
        return new Queue(ARTICLE_PUBLISHED_QUEUE, true);
    }

    /** 将文章发布路由键绑定到文章消费者队列。 */
    @Bean
    public Binding articlePublishedBinding(Queue articlePublishedQueue, TopicExchange articleEventExchange) {
        return BindingBuilder.bind(articlePublishedQueue)
                .to(articleEventExchange)
                .with(ARTICLE_PUBLISHED_ROUTING_KEY);
    }
}
