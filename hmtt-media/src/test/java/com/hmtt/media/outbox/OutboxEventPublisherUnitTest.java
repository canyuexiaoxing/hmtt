package com.hmtt.media.outbox;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.hmtt.media.domain.entity.MediaOutboxEvent;
import com.hmtt.media.mapper.MediaOutboxEventMapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不连接 broker，验证发布确认失败时不能误把 Outbox 标记为成功。 */
class OutboxEventPublisherUnitTest {
    private final MediaOutboxEventMapper mapper = mock(MediaOutboxEventMapper.class);
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);
    private final OutboxPublisherProperties properties = new OutboxPublisherProperties();
    private final OutboxEventPublisher publisher = new OutboxEventPublisher(mapper, rabbit, properties);
    private final MediaOutboxEvent event = new MediaOutboxEvent();

    @BeforeEach
    void preparePendingEvent() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), "outbox-unit"),
                MediaOutboxEvent.class);
        event.setId(1001L);
        event.setAggregateId(2001L);
        event.setPayload("{\"eventId\":1001,\"sourceMediaArticleId\":2001,\"authorId\":3001}");
        event.setStatus("PENDING");
        event.setRetryCount(0);
        when(mapper.selectList(any())).thenReturn(List.of(event));
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(1);
    }

    @Test
    void shouldMarkSuccessOnlyWhenBrokerAcknowledges() {
        brokerOutcome(true, false);
        assertThat(publisher.publishDueEvents()).isEqualTo(1);
        assertFinalStatus("PUBLISHED");
    }

    @Test
    void shouldRetryNegativeAcknowledgement() {
        brokerOutcome(false, false);
        assertThat(publisher.publishDueEvents()).isZero();
        assertFinalStatus("PENDING");
    }

    @Test
    void shouldNotTreatReturnedMessageAsSuccessEvenWhenAcknowledged() {
        brokerOutcome(true, true);
        assertThat(publisher.publishDueEvents()).isZero();
        assertFinalStatus("PENDING");
    }

    @Test
    void shouldRetryWhenConfirmationDoesNotArrive() {
        properties.setConfirmTimeoutSeconds(0);
        assertThat(publisher.publishDueEvents()).isZero();
        assertFinalStatus("PENDING");
    }

    @Test
    void shouldRetainFailedEventWhenRetriesAreExhausted() {
        event.setRetryCount(properties.getMaxRetryCount() - 1);
        brokerOutcome(false, false);
        assertThat(publisher.publishDueEvents()).isZero();
        assertFinalStatus("FAILED");
    }

    @Test
    void shouldNotSendWhenAnotherWorkerOwnsEvent() {
        when(mapper.update(isNull(), any(LambdaUpdateWrapper.class))).thenReturn(0);
        assertThat(publisher.publishDueEvents()).isZero();
        verifyNoInteractions(rabbit);
    }

    private void brokerOutcome(boolean acknowledged, boolean returned) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            if (returned) {
                correlation.setReturned(new ReturnedMessage(new Message(new byte[0], new MessageProperties()),
                        312, "NO_ROUTE", "hmtt.article.events", "article.published"));
            }
            correlation.getFuture().complete(new CorrelationData.Confirm(acknowledged,
                    acknowledged ? null : "test nack"));
            return null;
        }).when(rabbit).convertAndSend(eq("hmtt.article.events"), eq("article.published"),
                eq(event.getPayload()), any(CorrelationData.class));
    }

    private void assertFinalStatus(String status) {
        ArgumentCaptor<LambdaUpdateWrapper<MediaOutboxEvent>> updates =
                ArgumentCaptor.forClass(LambdaUpdateWrapper.class);
        verify(mapper, times(2)).update(isNull(), updates.capture());
        LambdaUpdateWrapper<MediaOutboxEvent> last = updates.getAllValues().get(1);
        last.getSqlSet();
        assertThat(last.getParamNameValuePairs()).containsValue(status);
    }
}
