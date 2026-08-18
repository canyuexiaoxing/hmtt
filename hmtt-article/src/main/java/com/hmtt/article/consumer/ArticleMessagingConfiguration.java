package com.hmtt.article.consumer;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 声明文章发布事件的消费队列与交换机绑定。 */
@Configuration(proxyBeanMethods = false)
public class ArticleMessagingConfiguration {

    public static final String ARTICLE_EVENT_EXCHANGE = "hmtt.article.events";
    public static final String ARTICLE_PUBLISHED_ROUTING_KEY = "article.published";
    public static final String ARTICLE_PUBLISHED_QUEUE = "hmtt.article.published";

    /** 声明发布事件主题交换机。 */
    @Bean
    public TopicExchange articleEventExchange() {
        return new TopicExchange(ARTICLE_EVENT_EXCHANGE, true, false);
    }

    /** 声明发布事件的持久化消费队列。 */
    @Bean
    public Queue articlePublishedQueue() {
        return new Queue(ARTICLE_PUBLISHED_QUEUE, true);
    }

    /** 绑定发布路由键与公开文章消费队列。 */
    @Bean
    public Binding articlePublishedBinding(Queue articlePublishedQueue, TopicExchange articleEventExchange) {
        return BindingBuilder.bind(articlePublishedQueue)
                .to(articleEventExchange)
                .with(ARTICLE_PUBLISHED_ROUTING_KEY);
    }
}
