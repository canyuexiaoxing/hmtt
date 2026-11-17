package com.hmtt.media.image;

import com.hmtt.media.exception.GlobalExceptionHandler;
import com.hmtt.media.mapper.MediaImageMapper;
import com.hmtt.media.security.CurrentPrincipalResolver;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 只使用 mock 和内存流验证作者图片 HTTP 契约。 */
class MediaImageControllerTest {
    private final MediaImageMapper mapper = mock(MediaImageMapper.class);
    private final MediaObjectStore store = mock(MediaObjectStore.class);
    private final MediaImageService service = new MediaImageService(mapper, store);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new MediaImageController(service, new CurrentPrincipalResolver()))
            .defaultRequest(get("/").accept("application/json"))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    /** 预览必须在请求内关闭流，使用私有且禁止存储的缓存策略。 */
    @Test void streamsSynchronouslyWithSafeHeadersAndCloses() throws Exception {
        TrackingStream input = new TrackingStream(2 * 1024 * 1024);
        ownedImage(input, 2 * 1024 * 1024);
        mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "1").header("X-User-Role", "USER"))
                .andExpect(request().asyncNotStarted()).andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Content-Disposition", "inline"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Length", "2097152"))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray()).hasSize(2097152));
        assertThat(input.closed).isTrue();
        assertThat(input.largestRead).isLessThanOrEqualTo(8192);
        assertThat(input.readCalls).isGreaterThan(1);
    }

    /** 上传故障必须返回脱敏的可重试状态，且不能标记成功。 */
    @Test void uploadFailureReturnsSanitized503() throws Exception {
        when(mapper.finishUpload(anyLong(), anyString())).thenReturn(1);
        doThrow(new IllegalStateException("secret-bucket/media/1/42 credential-detail"))
                .when(store).put(anyString(), any(), anyLong(), anyString());
        mvc.perform(multipart("/api/v1/media/images").file(new MockMultipartFile("file", "x.png", "image/png",
                        ImageFixtures.image("png"))).header("X-User-Id", "1").header("X-User-Role", "USER"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("message").value("图片暂时不可用"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .doesNotContain("secret-bucket", "media/1/42", "credential-detail"));
        verify(mapper).finishUpload(anyLong(), eq("FAILED"));
        verify(mapper, never()).finishUpload(anyLong(), eq("READY"));
    }

    /** 打开草稿对象失败时保持 503，不能先写图片响应头。 */
    @Test void previewOpenFailureReturnsSanitized503() throws Exception {
        ownedImage(new ByteArrayInputStream(new byte[1]), 1);
        when(store.open(anyString())).thenThrow(new IllegalStateException("secret-bucket/media/1/42"));
        mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "1").header("X-User-Role", "USER"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("message").value("图片暂时不可用"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-bucket", "media/1/42"));
    }

    /** 尚未输出字节时的延迟存储异常也必须转为脱敏 503 并关闭流。 */
    @Test void lazyStorageFailureReturns503AndCloses() throws Exception {
        java.util.concurrent.atomic.AtomicBoolean closed = new java.util.concurrent.atomic.AtomicBoolean();
        InputStream input = new InputStream() {
            @Override public int read() { throw new IllegalStateException("secret-bucket/media/1/42"); }
            @Override public void close() { closed.set(true); }
        };
        ownedImage(input, 8);
        mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "1").header("X-User-Role", "USER"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("message").value("图片暂时不可用"))
                .andExpect(header().doesNotExist("Content-Length"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(result -> assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-bucket", "media/1/42"));
        assertThat(closed.get()).isTrue();
    }

    /** 客户端输出异常仍必须关闭对象流，异常不携带内部标识。 */
    @Test void clientWriteFailureClosesStream() throws Exception {
        TrackingStream input = new TrackingStream(8192);
        ownedImage(input, 8192);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.addHeader("X-User-Id", "1"); request.addHeader("X-User-Role", "USER");
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        var out = mock(jakarta.servlet.ServletOutputStream.class);
        when(response.getOutputStream()).thenReturn(out);
        when(response.isCommitted()).thenReturn(true);
        doThrow(new IOException("private-output-detail")).when(out).write(any(byte[].class), anyInt(), anyInt());
        assertThatThrownBy(() -> new MediaImageController(service, new CurrentPrincipalResolver()).preview(42L, request, response))
                .isInstanceOf(IOException.class).hasMessage("图片传输中断").hasNoCause();
        assertThat(input.closed).isTrue();
    }

    /** 无登录身份和跨作者访问都不能打开 OSS。 */
    @Test void deniesMissingAndForeignIdentity() throws Exception {
        ownedImage(new ByteArrayInputStream(new byte[1]), 1);
        mvc.perform(get("/api/v1/media/images/42")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "2").header("X-User-Role", "USER"))
                .andExpect(status().isForbidden());
        verify(store, never()).open(anyString());
    }

    /** 流实际超限时停止输出并关闭，不能信任数据库大小。 */
    @Test void limitsOversizeBodyAndClosesOnFailure() throws Exception {
        TrackingStream input = new TrackingStream(5 * 1024 * 1024 + 1);
        ownedImage(input, 5 * 1024 * 1024);
        try {
            mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "1").header("X-User-Role", "USER"))
                    .andExpect(request().asyncNotStarted())
                    .andExpect(result -> assertThat(result.getResponse().getContentAsByteArray().length)
                            .isLessThanOrEqualTo(5 * 1024 * 1024));
        } catch (IOException expected) {
            assertThat(expected).hasMessage("图片传输中断");
        } catch (jakarta.servlet.ServletException expected) {
            assertThat(expected).hasRootCauseInstanceOf(IOException.class);
        }
        assertThat(input.closed).isTrue();
        assertThat(input.largestRead).isLessThanOrEqualTo(8192);
    }

    /** 空流、短流及超过声明长度的流，在未提交时统一清空图片响应并返回 503。 */
    @ParameterizedTest
    @ValueSource(ints = {0, 3, 9})
    void mismatchedLengthReturns503AndCloses(int actualSize) throws Exception {
        TrackingStream input = new TrackingStream(actualSize);
        ownedImage(input, 8);
        mvc.perform(get("/api/v1/media/images/42").header("X-User-Id", "1").header("X-User-Role", "USER"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().doesNotExist("Content-Length"))
                .andExpect(header().doesNotExist("Content-Disposition"))
                .andExpect(jsonPath("message").value("图片暂时不可用"));
        assertThat(input.closed).isTrue();
    }

    /** 超过声明长度的首块必须在取得输出流前拒绝，不能先写后校验。 */
    @Test
    void rejectsExcessBlockBeforeWriting() throws Exception {
        TrackingStream input = new TrackingStream(9);
        ownedImage(input, 8);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.addHeader("X-User-Id", "1"); request.addHeader("X-User-Role", "USER");
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        assertThatThrownBy(() -> new MediaImageController(service, new CurrentPrincipalResolver()).preview(42L, request, response))
                .isInstanceOf(MediaImageUnavailableException.class);
        verify(response, never()).getOutputStream();
        verify(response).reset();
        assertThat(input.closed).isTrue();
    }

    /** 已写出并提交后遇到短流或下一块超长，只能中断，不能 reset 或继续输出。 */
    @ParameterizedTest
    @CsvSource({"3,8", "8193,8192"})
    void committedLengthMismatchInterruptsAndCloses(int actualSize, int declaredSize) throws Exception {
        TrackingStream input = new TrackingStream(actualSize);
        ownedImage(input, declaredSize);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.addHeader("X-User-Id", "1"); request.addHeader("X-User-Role", "USER");
        var response = mock(jakarta.servlet.http.HttpServletResponse.class);
        var out = mock(jakarta.servlet.ServletOutputStream.class);
        var committed = new java.util.concurrent.atomic.AtomicBoolean();
        when(response.getOutputStream()).thenReturn(out);
        when(response.isCommitted()).thenAnswer(invocation -> committed.get());
        doAnswer(invocation -> { committed.set(true); return null; })
                .when(out).write(any(byte[].class), anyInt(), anyInt());
        assertThatThrownBy(() -> new MediaImageController(service, new CurrentPrincipalResolver()).preview(42L, request, response))
                .isInstanceOf(IOException.class).hasMessage("图片传输中断").hasNoCause();
        verify(out, times(1)).write(any(byte[].class), eq(0), eq(Math.min(actualSize, 8192)));
        verify(response, never()).reset();
        assertThat(input.closed).isTrue();
    }

    /** 设置当前作者的 READY 记录，存储始终为桩。 */
    private void ownedImage(InputStream input, long size) {
        MediaImage row = new MediaImage();
        row.setId(42L); row.setOwnerId(1L); row.setStatus("READY");
        row.setObjectKey("media/1/42"); row.setContentType("image/png"); row.setSizeBytes(size);
        when(mapper.selectById(42L)).thenReturn(row);
        when(store.open("media/1/42")).thenReturn(input);
    }

    /** 记录分块大小和关闭状态，禁止使用整流读取。 */
    private static final class TrackingStream extends InputStream {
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
