package com.hmtt.article.consumer;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import java.time.Duration;
import java.util.Map;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.retry.MessageRecoverer;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.retry.policy.SimpleRetryPolicy;

/** 声明文章发布事件的消费队列与交换机绑定。 */
@Configuration(proxyBeanMethods = false)
public class ArticleMessagingConfiguration {

    public static final String ARTICLE_EVENT_EXCHANGE = "hmtt.article.events";
    public static final String ARTICLE_PUBLISHED_ROUTING_KEY = "article.published";
    public static final String ARTICLE_PUBLISHED_QUEUE = "hmtt.article.published";
    public static final String ARTICLE_FAILURE_EXCHANGE = "hmtt.article.failures";
    public static final String ARTICLE_FAILED_ROUTING_KEY = "article.published.failed";
    public static final String ARTICLE_FAILED_QUEUE = "hmtt.article.published.failed";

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
    public Binding articlePublishedBinding(@Qualifier("articlePublishedQueue") Queue articlePublishedQueue,
                                           @Qualifier("articleEventExchange") TopicExchange articleEventExchange) {
        return BindingBuilder.bind(articlePublishedQueue)
                .to(articleEventExchange)
                .with(ARTICLE_PUBLISHED_ROUTING_KEY);
    }

    /** 新增持久化失败交换机，不改变既有业务队列声明。 */
    @Bean
    public TopicExchange articleFailureExchange() {
        return new TopicExchange(ARTICLE_FAILURE_EXCHANGE, true, false);
    }

    /** 失败消息保留到独立持久化队列，等待受控排查和重放。 */
    @Bean
    public Queue articleFailedQueue() {
        return new Queue(ARTICLE_FAILED_QUEUE, true);
    }

    /** 为失败副本配置明确路由。 */
    @Bean
    public Binding articleFailedBinding(@Qualifier("articleFailedQueue") Queue queue,
                                        @Qualifier("articleFailureExchange") TopicExchange exchange) {
        return BindingBuilder.bind(queue).to(exchange).with(ARTICLE_FAILED_ROUTING_KEY);
    }

    /** 创建等待 broker 确认并检查退回结果的失败保留器。 */
    @Bean
    public MessageRecoverer articleEventRecoverer(RabbitTemplate template,
            @Value("${hmtt.article.consumer.failure-confirm-timeout-ms:5000}") long timeoutMs) {
        return new ConfirmedArticleEventRecoverer(template, Duration.ofMillis(timeoutMs));
    }

    /** 最多执行三次；沿异常链识别永久契约错误并立即转入失败保留。 */
    @Bean
    public MethodInterceptor articleEventRetryAdvice(MessageRecoverer recoverer) {
        return RetryInterceptorBuilder.stateless()
                .retryPolicy(new SimpleRetryPolicy(3, Map.of(InvalidArticleEventException.class, false), true, true))
                .backOffOptions(100, 2.0, 200)
                .recoverer(recoverer)
                .build();
    }

    /** 先应用 Boot 属性，再接入专用 advice，保留 auto-startup 等外部配置。 */
    @Bean(name = "rabbitListenerContainerFactory")
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory,
            @Qualifier("articleEventRetryAdvice") MethodInterceptor advice) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setAdviceChain(advice);
        factory.setErrorHandler(error -> {
            // 替换默认会打印消息和异常链的错误处理，只向容器传递安全的重新入队信号。
            // 容器按监听失败类型继续消费，避免裸重新入队异常触发消费者重启。
            throw new ListenerExecutionFailedException("文章事件消费未完成，原消息重新入队",
                    new ImmediateRequeueAmqpException("失败事件尚未可靠保留"));
        });
        return factory;
    }
}
