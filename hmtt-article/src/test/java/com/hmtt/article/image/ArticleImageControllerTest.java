package com.hmtt.article.image;

import com.hmtt.article.exception.ArticleNotFoundException;
import com.hmtt.article.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 使用内存流验证公开读图的权限、响应头及资源释放。 */
class ArticleImageControllerTest {
    private final ArticleImageService service = mock(ArticleImageService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ArticleImageController(service))
            .defaultRequest(get("/").accept("application/json"))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test void unknownImageIsNotFoundEvenWithSpoofedIdentity() throws Exception {
        when(service.openPublished(42L)).thenThrow(new ArticleNotFoundException("图片不存在或暂不可阅读"));
        mvc.perform(get("/api/v1/articles/images/42").header("X-User-Id", "2001"))
                .andExpect(status().isNotFound());
    }

    @Test void publishedImageIsInlineAndHasSafeHeaders() throws Exception {
        byte[] bytes = {(byte) 0x89, 'P', 'N', 'G'};
        AtomicBoolean closed = new AtomicBoolean();
        ByteArrayInputStream input = new ByteArrayInputStream(bytes) {
            @Override public void close() throws java.io.IOException {
                closed.set(true);
                super.close();
            }
        };
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input,
                "image/png", bytes.length));
        MvcResult pending = mvc.perform(get("/api/v1/articles/images/42"))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().contentType("image/png")).andReturn();
        org.assertj.core.api.Assertions.assertThat(pending.getResponse().getContentAsByteArray()).isEqualTo(bytes);
        org.assertj.core.api.Assertions.assertThat(closed.get()).isTrue();
    }

    /** 打开失败时仍能返回未提交的 503 响应。 */
    @Test void unavailableObjectReturns503BeforeImageHeaders() throws Exception {
        when(service.openPublished(42L)).thenThrow(new ArticleImageUnavailableException());
        mvc.perform(get("/api/v1/articles/images/42"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("message").value("图片暂时不可用"));
    }

    /** 第一次读取失败时撤销图片响应头并关闭流。 */
    @Test void lazyStorageFailureReturns503AndCloses() throws Exception {
        AtomicBoolean closed = new AtomicBoolean();
        java.io.InputStream input = new java.io.InputStream() {
            @Override public int read() { throw new IllegalStateException("secret-bucket/media/1/42"); }
            @Override public void close() { closed.set(true); }
        };
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 8));
        mvc.perform(get("/api/v1/articles/images/42"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Content-Length"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("message").value("图片暂时不可用"));
        org.assertj.core.api.Assertions.assertThat(closed.get()).isTrue();
    }

    /** 客户端断开后也必须释放 OSS 流。 */
    @Test void clientWriteFailureClosesStream() throws Exception {
        TrackingStream input = new TrackingStream(8192);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 8192));
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        var out = mock(jakarta.servlet.ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(out);
        when(response.isCommitted()).thenReturn(true);
        doThrow(new java.io.IOException("private-output-detail")).when(out)
                .write(org.mockito.ArgumentMatchers.any(byte[].class), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ArticleImageController(service).read(42L, response))
                .isInstanceOf(java.io.IOException.class).hasMessage("图片传输中断").hasNoCause();
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
    }

    /** 大流仍按固定小块读取并在请求结束前关闭。 */
    @Test void largeBodyIsChunkedBoundedAndClosed() throws Exception {
        TrackingStream input = new TrackingStream(2 * 1024 * 1024);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 2097152));
        mvc.perform(get("/api/v1/articles/images/42"))
                .andExpect(request().asyncNotStarted()).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=300"))
                .andExpect(header().string("Content-Length", "2097152"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray()).hasSize(2097152));
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
        org.assertj.core.api.Assertions.assertThat(input.largestRead).isLessThanOrEqualTo(8192);
        org.assertj.core.api.Assertions.assertThat(input.readCalls).isGreaterThan(1);
    }

    /** 对象实际超限时立即停止输出并关闭。 */
    @Test void oversizedBodyIsStoppedAndClosed() throws Exception {
        TrackingStream input = new TrackingStream(5 * 1024 * 1024 + 1);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 5 * 1024 * 1024));
        try {
            mvc.perform(get("/api/v1/articles/images/42"))
                    .andExpect(request().asyncNotStarted())
                    .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getContentAsByteArray().length)
                            .isLessThanOrEqualTo(5 * 1024 * 1024));
        } catch (java.io.IOException expected) {
            org.assertj.core.api.Assertions.assertThat(expected).hasMessage("图片传输中断");
        } catch (jakarta.servlet.ServletException expected) {
            org.assertj.core.api.Assertions.assertThat(expected).hasRootCauseInstanceOf(java.io.IOException.class);
        }
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
    }

    /** 空流、短流及超过声明长度的流，在未提交时统一清空图片响应并返回 503。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 3, 9})
    void mismatchedLengthReturns503AndCloses(int actualSize) throws Exception {
        TrackingStream input = new TrackingStream(actualSize);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 8));
        mvc.perform(get("/api/v1/articles/images/42"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Content-Length"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("message").value("图片暂时不可用"));
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
    }

    /** 超过声明长度的首块必须在取得输出流前拒绝，不能先写后校验。 */
    @Test
    void rejectsExcessBlockBeforeWriting() throws Exception {
        TrackingStream input = new TrackingStream(9);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", 8));
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ArticleImageController(service).read(42L, response))
                .isInstanceOf(ArticleImageUnavailableException.class);
        verify(response, never()).getOutputStream();
        verify(response).reset();
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
    }

    /** 已写出并提交后遇到短流或下一块超长，只能中断，不能 reset 或继续输出。 */
    @ParameterizedTest
    @CsvSource({"3,8", "8193,8192"})
    void committedLengthMismatchInterruptsAndCloses(int actualSize, int declaredSize) throws Exception {
        TrackingStream input = new TrackingStream(actualSize);
        when(service.openPublished(42L)).thenReturn(new ArticleImageStream(input, "image/png", declaredSize));
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        var out = mock(jakarta.servlet.ServletOutputStream.class);
        var committed = new AtomicBoolean();
        when(response.getOutputStream()).thenReturn(out);
        when(response.isCommitted()).thenAnswer(invocation -> committed.get());
        doAnswer(invocation -> { committed.set(true); return null; }).when(out).write(
                org.mockito.ArgumentMatchers.any(byte[].class), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ArticleImageController(service).read(42L, response))
                .isInstanceOf(java.io.IOException.class).hasMessage("图片传输中断").hasNoCause();
        verify(out, times(1)).write(org.mockito.ArgumentMatchers.any(byte[].class),
                org.mockito.ArgumentMatchers.eq(0), org.mockito.ArgumentMatchers.eq(Math.min(actualSize, 8192)));
        verify(response, never()).reset();
        org.assertj.core.api.Assertions.assertThat(input.closed).isTrue();
    }

    /** 记录每次读取上限，避免一次性把图片装入内存。 */
    private static final class TrackingStream extends java.io.InputStream {
        private int remaining;
        private int largestRead;
        private int readCalls;
        private boolean closed;
        private TrackingStream(int size) { remaining = size; }
        @Override public int read() { throw new AssertionError("必须分块读取"); }
        @Override public int read(byte[] bytes, int off, int len) {
            largestRead = Math.max(largestRead, len); readCalls++;
            if (remaining == 0) return -1;
            int count = Math.min(remaining, len); remaining -= count; return count;
        }
        @Override public void close() { closed = true; }
    }
}
