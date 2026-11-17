package com.hmtt.article.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.hmtt.article.service.ArticlePublicationService;
import com.hmtt.model.event.ArticlePublishedEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 验证非法事件在事务服务调用前被拒绝，旧版完整消息仍可消费。 */
class ArticleEventValidationTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final ArticlePublicationService publication = mock(ArticlePublicationService.class);
    private final ArticlePublishedEventConsumer consumer = new ArticlePublishedEventConsumer(mapper, publication);
    private static final String LEGACY = """
            {"eventId":1,"sourceMediaArticleId":2,"authorId":3,"channelId":4,
             "title":"旧文章","content":"正文","publishedTime":"2026-11-17T10:00:00"}
            """;

    /** 非法 JSON、JSON null 和空输入都不能触达数据库服务。 */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "{broken", "null", "[]", "{}", "{\"eventId\":1,\"sourceMediaArticleId\":1}"})
    void rejectsMalformedOrEmptyPayload(String payload) {
        assertInvalid(() -> consumer.consume(payload));
    }

    /** 每个必填字段缺失时均应拒绝。 */
    @ParameterizedTest
    @ValueSource(strings = {"eventId", "sourceMediaArticleId", "authorId", "channelId", "title", "content", "publishedTime"})
    void rejectsMissingOrNullRequiredField(String field) throws Exception {
        ObjectNode node = (ObjectNode) mapper.readTree(LEGACY);
        node.remove(field);
        assertInvalid(() -> consumer.consume(node.toString()));
        node.putNull(field);
        assertInvalid(() -> consumer.consume(node.toString()));
    }

    /** 标识必须为正整数。 */
    @ParameterizedTest
    @ValueSource(strings = {"eventId", "sourceMediaArticleId", "authorId", "channelId"})
    void rejectsNonPositiveIds(String field) throws Exception {
        ObjectNode node = (ObjectNode) mapper.readTree(LEGACY);
        for (long value : new long[]{0, -1}) {
            node.put(field, value);
            assertInvalid(() -> consumer.consume(node.toString()));
        }
    }

    /** 标题和正文不能只含空白。 */
    @ParameterizedTest
    @ValueSource(strings = {"title", "content"})
    void rejectsBlankText(String field) throws Exception {
        ObjectNode node = (ObjectNode) mapper.readTree(LEGACY);
        node.put(field, " \t\n");
        assertInvalid(() -> consumer.consume(node.toString()));
    }

    /** 完整 JSON 后不允许追加第二个值或非法字符，ID 不允许小数截断。 */
    @ParameterizedTest
    @ValueSource(strings = {" {}", " trailing", " null"})
    void rejectsTrailingJson(String suffix) {
        assertInvalid(() -> consumer.consume(LEGACY + suffix));
    }

    /** JSON 小数不能被隐式截断成合法 ID。 */
    @Test
    void rejectsFractionalId() {
        assertInvalid(() -> consumer.consume(LEGACY.replace("\"eventId\":1", "\"eventId\":1.5")));
    }

    /** 直接调用入口也不能绕过校验。 */
    @Test
    void rejectsNullEvent() {
        assertInvalid(() -> consumer.consume((ArticlePublishedEvent) null));
    }

    /** 不要求旧消息补充内容格式和图片字段。 */
    @Test
    void acceptsCompleteLegacyEvent() {
        consumer.consume(LEGACY);
        verify(publication).publish(any(ArticlePublishedEvent.class));
    }

    /** 异常只公开固定类型和安全描述，不携带原始内容。 */
    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run).satisfies(error -> {
            assertThat(error.getClass().getSimpleName()).isEqualTo("InvalidArticleEventException");
            assertThat(error.getCause()).isNull();
        });
        verifyNoInteractions(publication);
    }
}
