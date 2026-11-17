package com.hmtt.media.image;

import com.hmtt.media.exception.MediaAccessDeniedException;
import com.hmtt.media.exception.MediaArticleException;
import com.hmtt.media.mapper.MediaImageMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.util.Arrays;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 使用 mock 存储验证上传边界及状态转换。 */
class MediaImageServiceTest {
    private final MediaImageMapper mapper = mock(MediaImageMapper.class);
    private final MediaObjectStore store = mock(MediaObjectStore.class);
    private final MediaImageService service = new MediaImageService(mapper, store);

    MediaImageServiceTest() { when(mapper.finishUpload(anyLong(), anyString())).thenReturn(1); }

    @Test void rejectsSvgAndOversizeBeforePersisting() {
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x.svg", "image/svg+xml",
                "<svg/>".getBytes()))).isInstanceOf(MediaArticleException.class);
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x.jpg", "image/jpeg",
                new byte[5 * 1024 * 1024 + 1]))).isInstanceOf(MediaArticleException.class);
        verifyNoInteractions(mapper, store);
    }

    @Test void doesNotExposeUploadingOrForeignImage() {
        MediaImage image = new MediaImage();
        image.setId(2L); image.setOwnerId(1L); image.setStatus("UPLOADING");
        when(mapper.selectById(2L)).thenReturn(image);
        assertThatThrownBy(() -> service.requireOwnedReady(1L, 2L))
                .isInstanceOf(MediaAccessDeniedException.class);
        image.setStatus("READY");
        assertThatThrownBy(() -> service.requireOwnedReady(3L, 2L))
                .isInstanceOf(MediaAccessDeniedException.class);
        verifyNoInteractions(store);
    }

    @Test void marksUploadReadyOnlyAfterObjectStoreSucceeds() throws Exception {
        byte[] png = ImageFixtures.image("png");
        Long id = service.upload(1L, new MockMultipartFile("file", "x.png", "image/png", png));
        assertThat(id).isNotNull();
        verify(mapper).insert(argThat((MediaImage image) -> "UPLOADING".equals(image.getStatus())
                && "image/png".equals(image.getContentType())));
        verify(store).put(anyString(), any(InputStream.class), eq((long) png.length), eq("image/png"));
        verify(mapper).finishUpload(id, "READY");
    }

    @Test void failedObjectStoreDoesNotCompleteUpload() throws Exception {
        byte[] png = ImageFixtures.image("png");
        doThrow(new RuntimeException("failed")).when(store).put(anyString(), any(), anyLong(), anyString());
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x.png", "image/png", png)))
                .isInstanceOf(RuntimeException.class).hasMessage("图片暂时不可用");
        verify(mapper).finishUpload(anyLong(), eq("FAILED"));
    }

    /** 上传及状态更新故障只记录图片 ID、异常类型和阶段，不附带异常对象。 */
    @ParameterizedTest @ValueSource(strings = {"PUT_OBJECT", "MARK_READY", "MARK_FAILED"})
    void logsFailureStagesWithoutSensitiveDetails(String failedStage) throws Exception {
        String sensitiveMessage = "credential-sentinel secret-bucket/media/1/42 private-message";
        if ("MARK_READY".equals(failedStage)) {
            when(mapper.finishUpload(anyLong(), eq("READY"))).thenThrow(new IllegalStateException(sensitiveMessage));
        } else {
            doThrow(new IllegalStateException(sensitiveMessage)).when(store)
                    .put(anyString(), any(), anyLong(), anyString());
        }
        if ("MARK_FAILED".equals(failedStage)) {
            when(mapper.finishUpload(anyLong(), eq("FAILED"))).thenThrow(new IllegalArgumentException(sensitiveMessage));
        }
        Logger logger = (Logger) LoggerFactory.getLogger(MediaImageService.class);
        ListAppender<ILoggingEvent> captured = new ListAppender<>();
        captured.start();
        logger.addAppender(captured);
        try {
            byte[] png = ImageFixtures.image("png");
            assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x.png", "image/png", png)))
                    .isInstanceOf(MediaImageUnavailableException.class).hasMessage("图片暂时不可用").hasNoCause();
            ArgumentCaptor<MediaImage> image = ArgumentCaptor.forClass(MediaImage.class);
            verify(mapper).insert(image.capture());
            assertThat(captured.list).hasSize("MARK_FAILED".equals(failedStage) ? 2 : 1);
            assertThat(captured.list.get(0).getFormattedMessage())
                    .contains("stage=" + ("MARK_READY".equals(failedStage) ? "MARK_READY" : "PUT_OBJECT"),
                            "exceptionType=java.lang.IllegalStateException");
            if ("MARK_FAILED".equals(failedStage)) {
                assertThat(captured.list.get(1).getFormattedMessage())
                        .contains("stage=MARK_FAILED", "exceptionType=java.lang.IllegalArgumentException");
            }
            for (ILoggingEvent event : captured.list) {
                assertThat(event.getFormattedMessage()).contains("imageId=" + image.getValue().getId())
                        .doesNotContain(sensitiveMessage, "credential-sentinel", "secret-bucket", "media/1/42", "private-message");
                assertThat(event.getThrowableProxy()).isNull();
                assertThat(event.getArgumentArray()).noneMatch(Throwable.class::isInstance);
            }
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    /** 三种完整图片都必须真正解码后才允许上传。 */
    @ParameterizedTest @ValueSource(strings = {"jpeg", "png", "webp"})
    void acceptsRealImages(String format) throws Exception {
        byte[] bytes = ImageFixtures.image(format);
        assertThat(service.upload(1L, new MockMultipartFile("file", "x." + format, "image/" + format, bytes)))
                .isPositive();
    }

    /** 文件签名不是有效图片，不能落库或发送至 OSS。 */
    @ParameterizedTest @ValueSource(strings = {"jpeg", "png", "webp"})
    void rejectsSignatureOnlyAndTruncatedImages(String format) throws Exception {
        byte[] full = ImageFixtures.image(format);
        for (int length : new int[]{"jpeg".equals(format) ? 3 : "png".equals(format) ? 8 : 12, full.length / 2}) {
            assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x", "image/" + format,
                    Arrays.copyOf(full, length)))).isInstanceOf(MediaArticleException.class);
        }
        verifyNoInteractions(mapper, store);
    }

    /** 有像素但缺失文件结尾也属于截断文件，不能被宽松解码器放行。 */
    @ParameterizedTest @ValueSource(strings = {"jpeg", "png", "webp"})
    void rejectsMissingContainerEnd(String format) throws Exception {
        byte[] bytes = ImageFixtures.image(format);
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x", "image/" + format,
                Arrays.copyOf(bytes, bytes.length - 1)))).isInstanceOf(MediaArticleException.class);
        verifyNoInteractions(mapper, store);
    }

    /** 解码前拒绝超过一千六百万像素的图片。 */
    @Test void rejectsExcessivePixelCountBeforePersisting() throws Exception {
        byte[] png = ImageFixtures.oversizedDimensions();
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x.png", "image/png", png)))
                .isInstanceOf(MediaArticleException.class);
        verifyNoInteractions(mapper, store);
    }

    /** MIME 不匹配、空文件不得产生外部副作用。 */
    @Test void rejectsEmptyAndMismatchedMime() throws Exception {
        byte[] png = ImageFixtures.image("png");
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", new byte[0])))
                .isInstanceOf(MediaArticleException.class);
        assertThatThrownBy(() -> service.upload(1L, new MockMultipartFile("file", "x", "image/jpeg", png)))
                .isInstanceOf(MediaArticleException.class);
        verifyNoInteractions(mapper, store);
    }
}
