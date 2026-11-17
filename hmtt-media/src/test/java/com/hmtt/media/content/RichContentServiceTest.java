package com.hmtt.media.content;

import com.hmtt.media.image.MediaImageService;
import com.hmtt.model.event.PublishedImage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.hmtt.media.exception.MediaArticleException;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RichContentServiceTest {
    private final MediaImageService images = mock(MediaImageService.class);
    private final RichContentService service = new RichContentService(images);

    /** 清理结果膨胀时必须在保存前拒绝，不能留下无法提审的草稿。 */
    @Test void rejectsExpandedHtmlBeforeSaving() {
        String input = "<p>" + "< ".repeat(13000) + "</p>";
        assertThat(input.length()).isLessThan(50000);
        assertThatThrownBy(() -> service.prepare(1L, "RICH_HTML", input))
                .isInstanceOf(MediaArticleException.class);
    }

    /** 边界正文保存后再次校验仍应成功。 */
    @Test void acceptsAndRevalidatesCanonicalLengthBoundary() {
        String input = "<p>" + "a".repeat(49993) + "</p>";
        PreparedContent first = service.prepare(1L, "RICH_HTML", input);
        assertThat(first.content()).hasSize(50000);
        assertThat(service.prepare(1L, "RICH_HTML", first.content()).content()).isEqualTo(first.content());
    }

    /** 同一图片的不同数字写法必须统一，且只校验一次归属。 */
    @Test void normalizesAndDeduplicatesImageIds() {
        when(images.requireOwnedReady(1L, 42L)).thenReturn(new PublishedImage(42L, "media/1/42", "image/png", 8));
        PreparedContent result = service.prepare(1L, "RICH_HTML",
                "<img data-hmtt-image-id='042'><img data-hmtt-image-id='+42'>");
        assertThat(result.content()).doesNotContain("042", "+42")
                .contains("data-hmtt-image-id=\"42\"");
        assertThat(result.images()).hasSize(1);
        verify(images, times(1)).requireOwnedReady(1L, 42L);
    }

    /** 非正数和溢出 ID 不得交给归属校验。 */
    @ParameterizedTest @ValueSource(strings = {"0", "-1", "9223372036854775808", "bad"})
    void rejectsInvalidImageIds(String id) {
        assertThatThrownBy(() -> service.prepare(1L, "RICH_HTML", "<img data-hmtt-image-id='" + id + "'>"))
                .isInstanceOf(MediaArticleException.class);
        verifyNoInteractions(images);
    }

    @Test void sanitizesHtmlAndKeepsOwnedImageIdOnly() {
        when(images.requireOwnedReady(1L, 42L)).thenReturn(new PublishedImage(42L, "media/1/42", "image/png", 8));
        PreparedContent content = service.prepare(1L, "RICH_HTML", "<p><strong>Hello</strong>"
                + "<img data-hmtt-image-id='42' src='https://evil.example/x' onerror='alert(1)'>"
                + "<script>alert(1)</script><a href='javascript:alert(1)'>bad</a></p>");
        assertThat(content.content()).contains("<strong>Hello</strong>", "data-hmtt-image-id=\"42\"")
                .doesNotContain("onerror", "javascript:", "https://evil.example", "<script>");
        assertThat(content.images()).hasSize(1);
    }

    @Test void leavesLegacyPlainTextUnchanged() {
        assertThat(service.prepare(1L, null, "<b>literal</b>").content()).isEqualTo("<b>literal</b>");
        verifyNoInteractions(images);
    }
}
